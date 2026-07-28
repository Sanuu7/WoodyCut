package dev.sanukey.woodycut.fell;

import dev.sanukey.woodycut.config.WoodyCutConfig;
import dev.sanukey.woodycut.tree.TreeBlock;
import dev.sanukey.woodycut.tree.WoodTypes;
import dev.sanukey.woodycut.util.Msg;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Removes one tree, a few blocks per tick.
 *
 * <p>Blocks arrive pre-sorted bottom-up (logs before leaves within each layer), so the
 * tree visibly dissolves upward from the cut instead of vanishing in a single frame.
 * Spreading the work also keeps a 400 block jungle giant off the tick budget.</p>
 *
 * <p>Every tick the task re-validates the world it is operating in: the player must still
 * be online and holding the same tool, chunks must still be loaded, and each block must
 * still be the kind of block it was when we scanned. Anything unexpected stops the task
 * rather than forcing the change through.</p>
 */
final class FellTask implements Consumer<ScheduledTask> {

    private enum Stop {
        COMPLETED,
        TOOL_BROKE,
        TOOL_SWAPPED,
        DURABILITY_BUDGET,
        PLAYER_GONE
    }

    private final Plugin plugin;
    private final FellingService service;
    private final WoodyCutConfig config;
    private final UUID playerId;
    private final World world;
    private final List<TreeBlock> blocks;
    private final Material toolType;
    private final int totalLogs;

    private int index;
    private int logsBroken;
    private int leavesBroken;
    private int durabilitySpent;
    private double durabilityCarry;
    private int effectCounter;
    private boolean toolBroken;
    private boolean finished;

    FellTask(Plugin plugin,
             FellingService service,
             WoodyCutConfig config,
             UUID playerId,
             World world,
             List<TreeBlock> blocks,
             Material toolType,
             int totalLogs) {
        this.plugin = plugin;
        this.service = service;
        this.config = config;
        this.playerId = playerId;
        this.world = world;
        this.blocks = blocks;
        this.toolType = toolType;
        this.totalLogs = totalLogs;
    }

    @Override
    public void accept(ScheduledTask task) {
        if (finished) {
            task.cancel();
            return;
        }

        Player player = plugin.getServer().getPlayer(playerId);
        if (player == null || !player.isOnline() || !world.equals(player.getWorld())) {
            stop(task, null, Stop.PLAYER_GONE);
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        if (!toolBroken && tool.getType() != toolType) {
            // Applying wear to whatever they swapped to would be wrong, so we bail out.
            stop(task, player, Stop.TOOL_SWAPPED);
            return;
        }

        // Snapshot used for drop calculation, so the last block still benefits from the
        // tool's enchantments even if that same block is what finally breaks the tool.
        final ItemStack dropTool = tool.clone();

        int budget = config.blocksPerTick();
        while (budget > 0 && index < blocks.size()) {
            TreeBlock target = blocks.get(index);
            index++;
            // Counting attempts rather than successes means a wall of protected or
            // already-missing blocks can never stall the task.
            budget--;

            if (!world.isChunkLoaded(target.x() >> 4, target.z() >> 4)) {
                continue;
            }

            Block block = world.getBlockAt(target.x(), target.y(), target.z());
            if (!stillMatches(block.getType(), target.leaf())) {
                continue;
            }

            boolean chargesDurability = !target.leaf()
                    && !toolBroken
                    && config.durabilityEnabled()
                    && config.durabilityCostPerLog() > 0.0D;

            if (chargesDurability) {
                if (config.protectLastDurabilityPoint() && remainingDurability(tool) <= 1) {
                    stop(task, player, Stop.DURABILITY_BUDGET);
                    return;
                }
                if (config.durabilityMaxTotal() > 0 && durabilitySpent >= config.durabilityMaxTotal()) {
                    stop(task, player, Stop.DURABILITY_BUDGET);
                    return;
                }

                tool = spendDurability(player, tool);
                if (tool.getType().isAir()) {
                    toolBroken = true;
                    // Vanilla order: the block still breaks, then the tool is gone.
                    breakBlock(block, player, dropTool, false);
                    logsBroken++;
                    if (config.stopWhenToolBreaks()) {
                        stop(task, player, Stop.TOOL_BROKE);
                        return;
                    }
                    continue;
                }
            }

            if (breakBlock(block, player, dropTool, target.leaf())) {
                if (target.leaf()) {
                    leavesBroken++;
                } else {
                    logsBroken++;
                }
            }
        }

        if (index >= blocks.size()) {
            stop(task, player, Stop.COMPLETED);
        }
    }

    /**
     * Applies this log's share of wear.
     *
     * <p>Fractional costs are accumulated so {@code cost-per-log: 0.5} really does mean
     * half the wear rather than being rounded away. {@link ItemStack#damage(int, org.bukkit.entity.LivingEntity)}
     * is used rather than editing the damage value directly: it runs the vanilla path,
     * so Unbreaking, the unbreakable component, creative mode, {@code PlayerItemDamageEvent},
     * {@code PlayerItemBreakEvent} and the break animation all behave normally.</p>
     *
     * @return the stack now in the main hand - an air stack means the tool just broke
     */
    private ItemStack spendDurability(Player player, ItemStack tool) {
        durabilityCarry += config.durabilityCostPerLog();
        int whole = (int) durabilityCarry;
        if (whole <= 0) {
            return tool;
        }
        durabilityCarry -= whole;

        if (config.durabilityMaxTotal() > 0) {
            whole = Math.min(whole, config.durabilityMaxTotal() - durabilitySpent);
        }
        if (whole <= 0) {
            return tool;
        }

        ItemStack damaged = tool.damage(whole, player);
        durabilitySpent += whole;
        player.getInventory().setItemInMainHand(damaged);
        return damaged;
    }

    /**
     * Removes a single block.
     *
     * <p>When enabled, a synthetic {@code BlockBreakEvent} is fired first so WorldGuard,
     * GriefPrevention, Towny, Lands, CoreProtect and friends get their say on every block
     * rather than just the one the player actually hit. A cancelled event leaves that block
     * standing and the rest of the tree continues.</p>
     *
     * @return true if the block was removed
     */
    private boolean breakBlock(Block block, Player player, ItemStack dropTool, boolean leaf) {
        boolean drop = !leaf || config.leavesDropItems();

        if (config.fireBlockBreakEvents() && (!leaf || config.fireEventsForLeaves())) {
            BlockBreakEvent probe = new BlockBreakEvent(block, player);
            probe.setDropItems(drop);

            InternalBreak.enter();
            try {
                plugin.getServer().getPluginManager().callEvent(probe);
            } finally {
                InternalBreak.exit();
            }

            if (probe.isCancelled()) {
                return false;
            }
            drop = probe.isDropItems();
        }

        final boolean effect = shouldPlayBreakEffect(leaf);

        if (drop) {
            ItemStack tool = (leaf && !config.leavesUseTool()) ? null : dropTool;
            block.breakNaturally(tool, effect, config.dropExperience());
        } else {
            block.setType(Material.AIR, false);
        }
        return true;
    }

    /**
     * Decides whether this block gets the full break burst.
     *
     * <p>Each break effect is a particle packet plus a sound packet broadcast to everyone
     * nearby. A large tree is several hundred blocks, and firing all of them over a second
     * or two is what made clients stutter - the server was fine, the clients were being
     * asked to render thousands of particles at once.</p>
     *
     * <p>So by default leaves - which are the large majority of the block count - get no
     * effect at all, and logs get one every {@code effect-sample-rate} blocks. The fall still
     * reads as a shower of breaking wood because the block updates themselves are unaffected;
     * there is simply far less to draw.</p>
     */
    private boolean shouldPlayBreakEffect(boolean leaf) {
        WoodyCutConfig.BreakEffects mode = config.blockBreakEffects();
        if (mode == WoodyCutConfig.BreakEffects.NONE) {
            return false;
        }
        if (leaf && !config.leafBreakEffects()) {
            return false;
        }
        if (mode == WoodyCutConfig.BreakEffects.ALL) {
            return true;
        }
        return (effectCounter++ % config.effectSampleRate()) == 0;
    }

    /** Guards against the world changing underneath us between the scan and the break. */
    private boolean stillMatches(Material type, boolean leaf) {
        if (leaf) {
            return WoodTypes.isVanillaLeaf(type)
                    || WoodTypes.isNetherWart(type)
                    || WoodTypes.isShroomlight(type)
                    || WoodTypes.isMushroomCap(type);
        }
        if (config.excludedLogMaterials().contains(type)) {
            return false;
        }
        return WoodTypes.isVanillaLog(type)
                || WoodTypes.isMushroomStem(type)
                || WoodTypes.isRoot(type)
                || config.extraLogMaterials().contains(type);
    }

    private int remainingDurability(ItemStack stack) {
        int max = stack.getType().getMaxDurability();
        if (max <= 0) {
            return Integer.MAX_VALUE;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof Damageable damageable) {
            return max - damageable.getDamage();
        }
        return Integer.MAX_VALUE;
    }

    private void stop(ScheduledTask task, Player player, Stop reason) {
        if (finished) {
            return;
        }
        finished = true;
        task.cancel();
        service.release(playerId);

        if (player == null) {
            return;
        }

        WoodyCutConfig.Messages messages = config.messages();

        if (reason == Stop.TOOL_BROKE) {
            player.sendMessage(Msg.parse(messages.prefix(), messages.toolBroke()));
        }

        if (config.actionBar() && (logsBroken > 0 || leavesBroken > 0)) {
            player.sendActionBar(Msg.parseRaw(messages.felled(),
                    "logs", Integer.toString(logsBroken),
                    "leaves", Integer.toString(leavesBroken),
                    "total", Integer.toString(totalLogs)));
        }

        if (config.completionSound() && logsBroken > 0) {
            playCompletionSound(player);
        }
    }

    private void playCompletionSound(Player player) {
        try {
            Sound sound = Sound.sound(
                    Key.key(config.completionSoundKey()),
                    Sound.Source.BLOCK,
                    config.completionSoundVolume(),
                    config.completionSoundPitch()
            );
            player.playSound(sound);
        } catch (Throwable ex) {
            // Cosmetic only - never let a bad sound key take the felling down with it.
            plugin.getLogger().log(Level.WARNING,
                    "Invalid effects.completion-sound-key \"" + config.completionSoundKey() + "\": " + ex.getMessage());
        }
    }
}
