package dev.sanukey.woodycut.util;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Per-player switches, stored in the player's persistent data container so they survive
 * restarts without WoodyCut owning any files of its own.
 */
public final class ToggleStore {

    private final NamespacedKey enabledKey;
    private final NamespacedKey netherKey;

    public ToggleStore(Plugin plugin) {
        this.enabledKey = new NamespacedKey(plugin, "fell_enabled");
        this.netherKey = new NamespacedKey(plugin, "fell_in_nether");
    }

    /** Both settings default to on for players who have never touched them. */
    public boolean isEnabled(Player player) {
        return read(player, enabledKey);
    }

    public void setEnabled(Player player, boolean enabled) {
        write(player, enabledKey, enabled);
    }

    public boolean isNetherEnabled(Player player) {
        return read(player, netherKey);
    }

    public void setNetherEnabled(Player player, boolean enabled) {
        write(player, netherKey, enabled);
    }

    private boolean read(Player player, NamespacedKey key) {
        Byte value = player.getPersistentDataContainer().get(key, PersistentDataType.BYTE);
        return value == null || value != 0;
    }

    private void write(Player player, NamespacedKey key, boolean enabled) {
        player.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) (enabled ? 1 : 0));
    }
}
