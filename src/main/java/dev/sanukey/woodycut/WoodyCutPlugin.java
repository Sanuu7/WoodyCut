package dev.sanukey.woodycut;

import dev.sanukey.woodycut.command.WoodyCutCommand;
import dev.sanukey.woodycut.config.WoodyCutConfig;
import dev.sanukey.woodycut.fell.FellingService;
import dev.sanukey.woodycut.listener.ChopListener;
import dev.sanukey.woodycut.listener.JoinListener;
import dev.sanukey.woodycut.util.ToggleStore;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * WoodyCut - break the bottom of a tree with an axe and the whole thing comes down,
 * leaves and all, with the axe taking wear for each log it removes.
 *
 * <p>Built for Paper 26.2 (Java 25).</p>
 */
public final class WoodyCutPlugin extends JavaPlugin {

    /** Logged on enable so it is obvious which build a server is actually running. */
    private static final String VERSION = "1.4.0";

    private volatile WoodyCutConfig config;
    private ToggleStore toggleStore;
    private FellingService fellingService;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.config = new WoodyCutConfig(this, getConfig());
        this.toggleStore = new ToggleStore(this);
        this.fellingService = new FellingService(this, config, toggleStore);

        getServer().getPluginManager().registerEvents(new ChopListener(fellingService), this);
        getServer().getPluginManager().registerEvents(new JoinListener(this), this);

        PluginCommand command = getCommand("woodycut");
        if (command == null) {
            getLogger().severe("The 'woodycut' command is missing from plugin.yml - commands are disabled.");
        } else {
            WoodyCutCommand executor = new WoodyCutCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        getLogger().info("WoodyCut " + VERSION + " enabled.");
    }

    @Override
    public void onDisable() {
        // Region scheduler tasks owned by this plugin are cancelled by the server on
        // disable, so any tree still falling simply stops where it is.
        getLogger().info("WoodyCut disabled.");
    }

    /**
     * Re-reads config.yml. Trees already falling keep the settings they started with,
     * because each task holds its own immutable config snapshot.
     */
    public void reloadPlugin() {
        reloadConfig();
        this.config = new WoodyCutConfig(this, getConfig());
        this.fellingService.applyConfig(this.config);
    }

    public WoodyCutConfig config() {
        return config;
    }

    public ToggleStore toggleStore() {
        return toggleStore;
    }

    public FellingService fellingService() {
        return fellingService;
    }
}
