package dev.sanukey.woodycut.fell;

import dev.sanukey.woodycut.config.WoodyCutConfig;
import dev.sanukey.woodycut.tree.ScannedTree;
import dev.sanukey.woodycut.tree.TreeScanner;
import dev.sanukey.woodycut.tree.WoodTypes;
import dev.sanukey.woodycut.util.Msg;
import dev.sanukey.woodycut.util.ToggleStore;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Decides whether a chop should turn into a fell, and owns the running fell tasks.
 */
public final class FellingService {

    public static final String PERMISSION_USE = "woodycut.use";

    private final Plugin plugin;
    private final ToggleStore toggleStore;

    private final Map<UUID, AtomicInteger> activePerPlayer = new ConcurrentHashMap<>();
    private final AtomicInteger activeGlobal = new AtomicInteger();

    private volatile WoodyCutConfig config;
    private volatile TreeScanner scanner;

    public FellingService(Plugin plugin, WoodyCutConfig config, ToggleStore toggleStore) {
        this.plugin = plugin;
        this.toggleStore = toggleStore;
        applyConfig(config);
    }

    public void applyConfig(WoodyCutConfig config) {
        this.config = config;
        this.scanner = new TreeScanner(config);
    }

    /** True while WoodyCut is firing its own synthetic break events. */
    public static boolean isInternalBreak() {
        return InternalBreak.isActive();
    }

    /**
     * Called from the {@code BlockBreakEvent} listener at MONITOR priority, meaning the
     * break was not cancelled by anything else. The origin block is still present at this
     * point; vanilla removes it once the event finishes, so it is deliberately excluded
     * from the blocks we handle ourselves.
     */
    public void handleChop(Player player, Block origin) {
        final WoodyCutConfig cfg = this.config;

        if (!cfg.enabled() || !cfg.isWorldAllowed(origin.getWorld().getName())) {
            return;
        }
        if (!player.hasPermission(PERMISSION_USE)) {
            return;
        }
        if (!isGameModeAllowed(player.getGameMode(), cfg)) {
            return;
        }
        if (!passesSneakRule(player, cfg)) {
            return;
        }
        if (!toggleStore.isEnabled(player)) {
            return;
        }
        if (origin.getWorld().getEnvironment() == World.Environment.NETHER
                && !toggleStore.isNetherEnabled(player)) {
            return;
        }

        final ItemStack tool = player.getInventory().getItemInMainHand();
        if (cfg.requireAxe() && !WoodTypes.isAxe(tool.getType())) {
            return;
        }

        final Material originType = origin.getType();
        final TreeScanner treeScanner = this.scanner;
        if (!treeScanner.canStartFell(originType)) {
            return;
        }

        final ScannedTree tree = treeScanner.scan(origin, originType);

        if (tree.status() == ScannedTree.Status.TOO_LARGE) {
            // Refused rather than half-done: a partly felled tree leaving its crown
            // floating is a worse outcome than the player finishing it by hand.
            player.sendActionBar(Msg.parseRaw(cfg.messages().treeTooLarge()));
            return;
        }
        if (!tree.isFellable()) {
            return;
        }

        if (!acquireSlot(player, cfg)) {
            player.sendActionBar(Msg.parseRaw(cfg.messages().busy()));
            return;
        }

        FellTask task = new FellTask(
                plugin,
                this,
                cfg,
                player.getUniqueId(),
                origin.getWorld(),
                tree.blocks(),
                tool.getType(),
                tree.logCount() + 1
        );

        // The region scheduler works on both Paper and Folia; on Paper it simply runs on
        // the main thread, so this costs nothing while staying forward compatible.
        plugin.getServer().getRegionScheduler().runAtFixedRate(
                plugin,
                origin.getLocation(),
                task,
                cfg.tickInterval(),
                cfg.tickInterval()
        );
    }

    private static boolean isGameModeAllowed(GameMode mode, WoodyCutConfig cfg) {
        return switch (mode) {
            case CREATIVE -> cfg.allowInCreative();
            case ADVENTURE -> cfg.allowInAdventure();
            case SPECTATOR -> false;
            default -> true;
        };
    }

    private static boolean passesSneakRule(Player player, WoodyCutConfig cfg) {
        if (cfg.sneakRequired()) {
            return player.isSneaking();
        }
        return !cfg.sneakDisables() || !player.isSneaking();
    }

    private boolean acquireSlot(Player player, WoodyCutConfig cfg) {
        if (activeGlobal.get() >= cfg.maxConcurrentGlobal()) {
            return false;
        }
        AtomicInteger mine = activePerPlayer.computeIfAbsent(player.getUniqueId(), id -> new AtomicInteger());
        if (mine.get() >= cfg.maxConcurrentPerPlayer()) {
            return false;
        }
        mine.incrementAndGet();
        activeGlobal.incrementAndGet();
        return true;
    }

    void release(UUID playerId) {
        AtomicInteger mine = activePerPlayer.get(playerId);
        if (mine != null && mine.decrementAndGet() <= 0) {
            activePerPlayer.remove(playerId, mine);
        }
        activeGlobal.updateAndGet(current -> Math.max(0, current - 1));
    }

    public int activeFellCount() {
        return activeGlobal.get();
    }
}
