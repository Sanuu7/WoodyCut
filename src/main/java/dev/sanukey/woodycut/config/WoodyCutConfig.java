package dev.sanukey.woodycut.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;

/**
 * Immutable snapshot of config.yml. Rebuilt from scratch on every reload so a
 * running felling task can never observe a half-applied configuration.
 */
public final class WoodyCutConfig {

    public enum WorldMode {
        BLACKLIST,
        WHITELIST
    }

    /** How much of the block break particle burst and sound to play. */
    public enum BreakEffects {
        ALL,
        SAMPLED,
        NONE
    }

    // ---- general ------------------------------------------------------------
    private final boolean enabled;
    private final WorldMode worldMode;
    private final Set<String> worldList;

    // ---- trigger ------------------------------------------------------------
    private final boolean requireAxe;
    private final boolean sneakDisables;
    private final boolean sneakRequired;
    private final boolean allowInCreative;
    private final boolean allowInAdventure;

    // ---- detection ----------------------------------------------------------
    private final boolean sameSpeciesOnly;
    private final int maxLogs;
    private final int maxLeaves;
    private final int maxRadius;
    private final int maxHeight;
    private final int minLogs;
    private final int minLeaves;
    private final boolean requireNaturalLeaves;
    private final boolean includeHugeMushrooms;
    private final boolean includeNetherFungiCanopy;
    private final boolean includeShroomlight;
    private final int leafSearchDepth;
    private final int logConnectivity;
    private final boolean respectSurvivingLogs;
    private final int trunkBandHeight;
    private final boolean breakRoots;
    private final int rootMaxDepth;
    private final int rootMaxRadius;
    private final Set<Material> extraLogMaterials;
    private final Set<Material> excludedLogMaterials;

    // ---- felling ------------------------------------------------------------
    private final int blocksPerTick;
    private final int tickInterval;
    private final int maxConcurrentPerPlayer;
    private final int maxConcurrentGlobal;
    private final boolean dropExperience;

    // ---- leaves -------------------------------------------------------------
    private final boolean breakLeaves;
    private final boolean leavesDropItems;
    private final boolean leavesUseTool;

    // ---- durability ---------------------------------------------------------
    private final boolean durabilityEnabled;
    private final double durabilityCostPerLog;
    private final int durabilityMaxTotal;
    private final boolean stopWhenToolBreaks;
    private final boolean protectLastDurabilityPoint;

    // ---- protection ---------------------------------------------------------
    private final boolean fireBlockBreakEvents;
    private final boolean fireEventsForLeaves;

    // ---- effects ------------------------------------------------------------
    private final boolean actionBar;
    private final BreakEffects blockBreakEffects;
    private final int effectSampleRate;
    private final boolean leafBreakEffects;
    private final boolean completionSound;
    private final String completionSoundKey;
    private final float completionSoundVolume;
    private final float completionSoundPitch;

    // ---- join banner and help -----------------------------------------------
    private final boolean joinMessageEnabled;
    private final long joinMessageDelayTicks;
    private final List<String> joinMessageLines;
    private final List<String> helpLines;

    private final Messages messages;

    private static final List<String> DEFAULT_JOIN_LINES = List.of(
            "<dark_green>▎</dark_green> <green><bold>WoodyCut</bold></green> <dark_gray>·</dark_gray> <gray>by sanukey</gray> <dark_gray>·</dark_gray> <gray>chop the bottom of a tree and the whole thing falls.</gray>",
            "<dark_green>▎</dark_green> <gray>Hold <white><bold>SHIFT</bold></white> while breaking to fell just one block.</gray>",
            "<dark_green>▎</dark_green> <gray>Type <green>/woodycut help</green> for more.</gray>"
    );

    private static final List<String> DEFAULT_HELP_LINES = List.of(
            "<dark_green>▎</dark_green> <green><bold>WoodyCut</bold></green>",
            "<dark_green>▎</dark_green> <gray>Break the bottom log of a tree with an axe and the whole tree falls,</gray>",
            "<dark_green>▎</dark_green> <gray>leaves and all. Your axe wears down one point per log, same as by hand.</gray>",
            "<dark_green>▎</dark_green> ",
            "<dark_green>▎</dark_green> <white>SHIFT + break</white> <dark_gray>-</dark_gray> <gray>fell just the one block</gray>",
            "<dark_green>▎</dark_green> <green>/woodycut off</green> <dark_gray>-</dark_gray> <gray>turn felling off for yourself</gray>",
            "<dark_green>▎</dark_green> <green>/woodycut on</green> <dark_gray>-</dark_gray> <gray>turn it back on</gray>",
            "<dark_green>▎</dark_green> <green>/woodycut nether off</green> <dark_gray>-</dark_gray> <gray>stop felling huge fungi in the nether</gray>",
            "<dark_green>▎</dark_green> <green>/woodycut nether on</green> <dark_gray>-</dark_gray> <gray>allow it again</gray>",
            "<dark_green>▎</dark_green> <gray>These are your own settings. They don't affect anyone else.</gray>"
    );

    public WoodyCutConfig(Plugin plugin, FileConfiguration cfg) {
        this.enabled = cfg.getBoolean("enabled", true);

        WorldMode mode;
        try {
            mode = WorldMode.valueOf(cfg.getString("worlds.mode", "BLACKLIST").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid worlds.mode, falling back to BLACKLIST.");
            mode = WorldMode.BLACKLIST;
        }
        this.worldMode = mode;
        this.worldList = Set.copyOf(cfg.getStringList("worlds.list").stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList());

        this.requireAxe = cfg.getBoolean("trigger.require-axe", true);
        this.sneakDisables = cfg.getBoolean("trigger.sneak-disables", true);
        this.sneakRequired = cfg.getBoolean("trigger.sneak-required", false);
        this.allowInCreative = cfg.getBoolean("trigger.allow-in-creative", false);
        this.allowInAdventure = cfg.getBoolean("trigger.allow-in-adventure", false);

        this.sameSpeciesOnly = cfg.getBoolean("detection.same-species-only", true);
        this.maxLogs = Math.max(1, cfg.getInt("detection.max-logs", 2000));
        this.maxLeaves = Math.max(0, cfg.getInt("detection.max-leaves", 6000));
        this.maxRadius = Math.max(1, cfg.getInt("detection.max-radius", 20));
        this.maxHeight = Math.max(1, cfg.getInt("detection.max-height", 96));
        this.minLogs = Math.max(1, cfg.getInt("detection.min-logs", 2));
        this.minLeaves = Math.max(0, cfg.getInt("detection.min-leaves", 4));
        this.requireNaturalLeaves = cfg.getBoolean("detection.require-natural-leaves", true);
        this.includeHugeMushrooms = cfg.getBoolean("detection.include-huge-mushrooms", false);
        this.includeNetherFungiCanopy = cfg.getBoolean("detection.include-nether-fungi-canopy", true);
        this.includeShroomlight = cfg.getBoolean("detection.include-shroomlight", true);
        this.leafSearchDepth = Math.max(1, cfg.getInt("detection.leaf-search-depth", 7));

        int connectivity = cfg.getInt("detection.log-connectivity", 26);
        if (connectivity != 6 && connectivity != 18 && connectivity != 26) {
            plugin.getLogger().warning("detection.log-connectivity must be 6, 18 or 26 - falling back to 18.");
            connectivity = 18;
        }
        this.logConnectivity = connectivity;
        this.respectSurvivingLogs = cfg.getBoolean("detection.respect-surviving-logs", true);
        this.trunkBandHeight = Math.max(0, cfg.getInt("detection.trunk-band-height", 3));
        this.breakRoots = cfg.getBoolean("detection.break-roots", true);
        this.rootMaxDepth = Math.max(0, cfg.getInt("detection.root-max-depth", 8));
        this.rootMaxRadius = Math.max(1, cfg.getInt("detection.root-max-radius", 6));

        this.extraLogMaterials = parseMaterials(plugin, cfg.getStringList("detection.extra-log-materials"),
                "detection.extra-log-materials");
        this.excludedLogMaterials = parseMaterials(plugin, cfg.getStringList("detection.excluded-log-materials"),
                "detection.excluded-log-materials");

        this.blocksPerTick = Math.max(1, cfg.getInt("felling.blocks-per-tick", 12));
        this.tickInterval = Math.max(1, cfg.getInt("felling.tick-interval", 1));
        this.maxConcurrentPerPlayer = Math.max(1, cfg.getInt("felling.max-concurrent-per-player", 3));
        this.maxConcurrentGlobal = Math.max(1, cfg.getInt("felling.max-concurrent-global", 40));
        this.dropExperience = cfg.getBoolean("felling.drop-experience", true);

        this.breakLeaves = cfg.getBoolean("leaves.break-leaves", true);
        this.leavesDropItems = cfg.getBoolean("leaves.drop-items", true);
        this.leavesUseTool = cfg.getBoolean("leaves.use-tool-for-drops", true);

        this.durabilityEnabled = cfg.getBoolean("durability.enabled", true);
        this.durabilityCostPerLog = Math.max(0.0D, cfg.getDouble("durability.cost-per-log", 1.0D));
        this.durabilityMaxTotal = Math.max(0, cfg.getInt("durability.max-total", 0));
        this.stopWhenToolBreaks = cfg.getBoolean("durability.stop-when-tool-breaks", true);
        this.protectLastDurabilityPoint = cfg.getBoolean("durability.protect-last-durability-point", false);

        this.fireBlockBreakEvents = cfg.getBoolean("protection.fire-block-break-events", true);
        this.fireEventsForLeaves = cfg.getBoolean("protection.fire-events-for-leaves", true);

        this.actionBar = cfg.getBoolean("effects.action-bar", false);

        BreakEffects effects;
        try {
            effects = BreakEffects.valueOf(
                    cfg.getString("effects.block-break-effects", "SAMPLED").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid effects.block-break-effects, falling back to SAMPLED.");
            effects = BreakEffects.SAMPLED;
        }
        this.blockBreakEffects = effects;
        this.effectSampleRate = Math.max(1, cfg.getInt("effects.effect-sample-rate", 5));
        this.leafBreakEffects = cfg.getBoolean("effects.leaf-break-effects", false);

        this.completionSound = cfg.getBoolean("effects.completion-sound", true);
        this.completionSoundKey = cfg.getString("effects.completion-sound-key", "minecraft:block_wood_break");
        this.completionSoundVolume = (float) cfg.getDouble("effects.completion-sound-volume", 0.8D);
        this.completionSoundPitch = (float) cfg.getDouble("effects.completion-sound-pitch", 0.6D);

        this.joinMessageEnabled = cfg.getBoolean("join-message.enabled", true);
        this.joinMessageDelayTicks = Math.max(1, cfg.getInt("join-message.delay-ticks", 40));
        this.joinMessageLines = readLines(cfg, "join-message.lines", DEFAULT_JOIN_LINES);
        this.helpLines = readLines(cfg, "help-lines", DEFAULT_HELP_LINES);

        this.messages = new Messages(cfg);
    }

    private static List<String> readLines(FileConfiguration cfg, String path, List<String> fallback) {
        List<String> lines = cfg.getStringList(path);
        return (lines == null || lines.isEmpty()) ? fallback : List.copyOf(lines);
    }

    private static Set<Material> parseMaterials(Plugin plugin, List<String> raw, String path) {
        Set<Material> out = EnumSet.noneOf(Material.class);
        for (String entry : raw) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            Material material = Material.matchMaterial(entry.trim());
            if (material == null) {
                plugin.getLogger().log(Level.WARNING, "Unknown material \"{0}\" in {1}, ignoring it.",
                        new Object[]{entry, path});
                continue;
            }
            out.add(material);
        }
        return out.isEmpty() ? Set.of() : Set.copyOf(out);
    }

    public boolean isWorldAllowed(String worldName) {
        boolean listed = worldList.contains(worldName.toLowerCase(Locale.ROOT));
        return worldMode == WorldMode.WHITELIST ? listed : !listed;
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean requireAxe() {
        return requireAxe;
    }

    public boolean sneakDisables() {
        return sneakDisables;
    }

    public boolean sneakRequired() {
        return sneakRequired;
    }

    public boolean allowInCreative() {
        return allowInCreative;
    }

    public boolean allowInAdventure() {
        return allowInAdventure;
    }

    public boolean sameSpeciesOnly() {
        return sameSpeciesOnly;
    }

    public int maxLogs() {
        return maxLogs;
    }

    public int maxLeaves() {
        return maxLeaves;
    }

    public int maxRadius() {
        return maxRadius;
    }

    public int maxHeight() {
        return maxHeight;
    }

    public int minLogs() {
        return minLogs;
    }

    public int minLeaves() {
        return minLeaves;
    }

    public boolean requireNaturalLeaves() {
        return requireNaturalLeaves;
    }

    public boolean includeHugeMushrooms() {
        return includeHugeMushrooms;
    }

    public boolean includeNetherFungiCanopy() {
        return includeNetherFungiCanopy;
    }

    public boolean includeShroomlight() {
        return includeShroomlight;
    }

    public int leafSearchDepth() {
        return leafSearchDepth;
    }

    /** 6 = faces only, 18 = faces and edges, 26 = also corner-to-corner. */
    public int logConnectivity() {
        return logConnectivity;
    }

    public boolean respectSurvivingLogs() {
        return respectSurvivingLogs;
    }

    /** How far above the cut still counts as "trunk base" when telling two trees apart. */
    public int trunkBandHeight() {
        return trunkBandHeight;
    }

    public boolean breakRoots() {
        return breakRoots;
    }

    public int rootMaxDepth() {
        return rootMaxDepth;
    }

    /** Keeps the root search from chaining across a swamp into a neighbour's root mat. */
    public int rootMaxRadius() {
        return rootMaxRadius;
    }

    public Set<Material> extraLogMaterials() {
        return extraLogMaterials;
    }

    public Set<Material> excludedLogMaterials() {
        return excludedLogMaterials;
    }

    public int blocksPerTick() {
        return blocksPerTick;
    }

    public int tickInterval() {
        return tickInterval;
    }

    public int maxConcurrentPerPlayer() {
        return maxConcurrentPerPlayer;
    }

    public int maxConcurrentGlobal() {
        return maxConcurrentGlobal;
    }

    public boolean dropExperience() {
        return dropExperience;
    }

    public boolean breakLeaves() {
        return breakLeaves;
    }

    public boolean leavesDropItems() {
        return leavesDropItems;
    }

    public boolean leavesUseTool() {
        return leavesUseTool;
    }

    public boolean durabilityEnabled() {
        return durabilityEnabled;
    }

    public double durabilityCostPerLog() {
        return durabilityCostPerLog;
    }

    public int durabilityMaxTotal() {
        return durabilityMaxTotal;
    }

    public boolean stopWhenToolBreaks() {
        return stopWhenToolBreaks;
    }

    public boolean protectLastDurabilityPoint() {
        return protectLastDurabilityPoint;
    }

    public boolean fireBlockBreakEvents() {
        return fireBlockBreakEvents;
    }

    public boolean fireEventsForLeaves() {
        return fireEventsForLeaves;
    }

    public boolean actionBar() {
        return actionBar;
    }

    public BreakEffects blockBreakEffects() {
        return blockBreakEffects;
    }

    public int effectSampleRate() {
        return effectSampleRate;
    }

    public boolean leafBreakEffects() {
        return leafBreakEffects;
    }

    public boolean completionSound() {
        return completionSound;
    }

    public String completionSoundKey() {
        return completionSoundKey;
    }

    public float completionSoundVolume() {
        return completionSoundVolume;
    }

    public float completionSoundPitch() {
        return completionSoundPitch;
    }

    public boolean joinMessageEnabled() {
        return joinMessageEnabled;
    }

    public long joinMessageDelayTicks() {
        return joinMessageDelayTicks;
    }

    public List<String> joinMessageLines() {
        return joinMessageLines;
    }

    public List<String> helpLines() {
        return helpLines;
    }

    public Messages messages() {
        return messages;
    }

    /** MiniMessage strings, read once at load. */
    public static final class Messages {

        private final String prefix;
        private final String toggledOn;
        private final String toggledOff;
        private final String netherOn;
        private final String netherOff;
        private final String statusOn;
        private final String statusOff;
        private final String reloaded;
        private final String noPermission;
        private final String playersOnly;
        private final String usage;
        private final String felled;
        private final String toolBroke;
        private final String treeTooLarge;
        private final String busy;

        Messages(FileConfiguration cfg) {
            this.prefix = cfg.getString("messages.prefix",
                    "<dark_green>[</dark_green><green>WoodyCut</green><dark_green>]</dark_green> ");
            this.toggledOn = cfg.getString("messages.toggled-on",
                    "<green>Tree felling enabled.</green>");
            this.toggledOff = cfg.getString("messages.toggled-off",
                    "<red>Tree felling disabled.</red>");
            this.netherOn = cfg.getString("messages.nether-on",
                    "<green>Felling is on in the nether.</green>");
            this.netherOff = cfg.getString("messages.nether-off",
                    "<red>Felling is off in the nether.</red>");
            this.statusOn = cfg.getString("messages.status-on",
                    "<gray>Tree felling is currently <green>on</green>.</gray>");
            this.statusOff = cfg.getString("messages.status-off",
                    "<gray>Tree felling is currently <red>off</red>.</gray>");
            this.reloaded = cfg.getString("messages.reloaded",
                    "<green>Configuration reloaded.</green>");
            this.noPermission = cfg.getString("messages.no-permission",
                    "<red>You do not have permission to do that.</red>");
            this.playersOnly = cfg.getString("messages.players-only",
                    "<red>That command can only be used by a player.</red>");
            this.usage = cfg.getString("messages.usage",
                    "<gray>Usage: <white>/woodycut on | off | nether on | nether off | help</white></gray>");
            this.felled = cfg.getString("messages.felled",
                    "<green>Felled <white><logs></white> logs and <white><leaves></white> leaves.</green>");
            this.toolBroke = cfg.getString("messages.tool-broke",
                    "<red>Your axe broke - the rest of the tree is still standing.</red>");
            this.treeTooLarge = cfg.getString("messages.tree-too-large",
                    "<yellow>That tree is too big to fell in one go.</yellow>");
            this.busy = cfg.getString("messages.busy",
                    "<yellow>You already have too many trees falling right now.</yellow>");
        }

        public String prefix() {
            return prefix;
        }

        public String toggledOn() {
            return toggledOn;
        }

        public String toggledOff() {
            return toggledOff;
        }

        public String netherOn() {
            return netherOn;
        }

        public String netherOff() {
            return netherOff;
        }

        public String statusOn() {
            return statusOn;
        }

        public String statusOff() {
            return statusOff;
        }

        public String reloaded() {
            return reloaded;
        }

        public String noPermission() {
            return noPermission;
        }

        public String playersOnly() {
            return playersOnly;
        }

        public String usage() {
            return usage;
        }

        public String felled() {
            return felled;
        }

        public String toolBroke() {
            return toolBroke;
        }

        public String treeTooLarge() {
            return treeTooLarge;
        }

        public String busy() {
            return busy;
        }
    }
}
