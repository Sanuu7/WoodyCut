package dev.sanukey.woodycut.command;

import dev.sanukey.woodycut.WoodyCutPlugin;
import dev.sanukey.woodycut.config.WoodyCutConfig;
import dev.sanukey.woodycut.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /woodycut on | off | nether on | nether off | help | reload}
 *
 * <p>Everything except {@code reload} is a personal setting, so one player switching felling
 * off never affects anyone else.</p>
 */
public final class WoodyCutCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION_RELOAD = "woodycut.reload";

    private final WoodyCutPlugin plugin;

    public WoodyCutCommand(WoodyCutPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        WoodyCutConfig.Messages messages = plugin.config().messages();
        String prefix = messages.prefix();

        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("reload")) {
            if (!sender.hasPermission(PERMISSION_RELOAD)) {
                sender.sendMessage(Msg.parse(prefix, messages.noPermission()));
                return true;
            }
            plugin.reloadPlugin();
            WoodyCutConfig.Messages fresh = plugin.config().messages();
            sender.sendMessage(Msg.parse(fresh.prefix(), fresh.reloaded()));
            return true;
        }

        if (sub.equals("help")) {
            for (String line : plugin.config().helpLines()) {
                sender.sendMessage(Msg.parseRaw(line));
            }
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.parse(prefix, messages.playersOnly()));
            return true;
        }

        switch (sub) {
            case "on" -> {
                plugin.toggleStore().setEnabled(player, true);
                player.sendMessage(Msg.parse(prefix, messages.toggledOn()));
            }
            case "off" -> {
                plugin.toggleStore().setEnabled(player, false);
                player.sendMessage(Msg.parse(prefix, messages.toggledOff()));
            }
            case "nether" -> {
                if (args.length < 2) {
                    boolean current = plugin.toggleStore().isNetherEnabled(player);
                    player.sendMessage(Msg.parse(prefix,
                            current ? messages.netherOn() : messages.netherOff()));
                    return true;
                }
                String value = args[1].toLowerCase(Locale.ROOT);
                if (value.equals("on")) {
                    plugin.toggleStore().setNetherEnabled(player, true);
                    player.sendMessage(Msg.parse(prefix, messages.netherOn()));
                } else if (value.equals("off")) {
                    plugin.toggleStore().setNetherEnabled(player, false);
                    player.sendMessage(Msg.parse(prefix, messages.netherOff()));
                } else {
                    player.sendMessage(Msg.parse(prefix, messages.usage()));
                }
            }
            default -> {
                for (String line : plugin.config().helpLines()) {
                    player.sendMessage(Msg.parseRaw(line));
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();

        if (args.length == 1) {
            String partial = args[0].toLowerCase(Locale.ROOT);
            for (String sub : List.of("on", "off", "nether", "help")) {
                if (sub.startsWith(partial)) {
                    out.add(sub);
                }
            }
            if ("reload".startsWith(partial) && sender.hasPermission(PERMISSION_RELOAD)) {
                out.add("reload");
            }
            return out;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("nether")) {
            String partial = args[1].toLowerCase(Locale.ROOT);
            for (String value : List.of("on", "off")) {
                if (value.startsWith(partial)) {
                    out.add(value);
                }
            }
        }
        return out;
    }
}
