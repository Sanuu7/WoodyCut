package dev.sanukey.woodycut.listener;

import dev.sanukey.woodycut.WoodyCutPlugin;
import dev.sanukey.woodycut.util.Msg;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Greets each player with a short banner explaining how felling works, since the plugin
 * changes a core interaction and there is nothing else to discover it from.
 */
public final class JoinListener implements Listener {

    private final WoodyCutPlugin plugin;

    public JoinListener(WoodyCutPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.config().joinMessageEnabled()) {
            return;
        }

        final Player player = event.getPlayer();

        // Delayed slightly so the banner lands after the server's own join spam
        // rather than being scrolled away by it.
        plugin.getServer().getGlobalRegionScheduler().runDelayed(plugin, task -> {
            if (!player.isOnline()) {
                return;
            }
            for (String line : plugin.config().joinMessageLines()) {
                player.sendMessage(Msg.parseRaw(line));
            }
        }, plugin.config().joinMessageDelayTicks());
    }
}
