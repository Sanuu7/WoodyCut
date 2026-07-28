package dev.sanukey.woodycut.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.logging.Logger;

/**
 * Thin MiniMessage wrapper. Placeholders are substituted before parsing, so
 * message strings stay readable in config.yml.
 *
 * <p>Rendering is defensive on purpose. MiniMessage lives in the server's bundled Adventure
 * library, and if that ever moves or changes shape the failure is a linkage error thrown deep
 * inside a listener - which is silent to the player and just makes chat output vanish. Rather
 * than lose the message, the first failure is logged loudly and every message after it falls
 * back to plain text with the tags stripped. Ugly beats invisible.</p>
 */
public final class Msg {

    private static volatile MiniMessage mini;
    private static volatile boolean miniUnavailable;

    private Msg() {
    }

    public static Component parse(String raw) {
        return render(raw);
    }

    public static Component parse(String prefix, String raw) {
        return render(prefix + raw);
    }

    public static Component parse(String prefix, String raw, String... placeholderPairs) {
        return render(prefix + replace(raw, placeholderPairs));
    }

    public static Component parseRaw(String raw, String... placeholderPairs) {
        return render(replace(raw, placeholderPairs));
    }

    private static Component render(String raw) {
        if (!miniUnavailable) {
            try {
                MiniMessage instance = mini;
                if (instance == null) {
                    instance = MiniMessage.miniMessage();
                    mini = instance;
                }
                return instance.deserialize(raw);
            } catch (Throwable failure) {
                miniUnavailable = true;
                Logger.getLogger("WoodyCut").severe(
                        "MiniMessage is unavailable on this server (" + failure
                                + "). Falling back to plain text for all messages.");
            }
        }
        return Component.text(stripTags(raw));
    }

    /** Crude tag stripper for the fallback path - good enough to keep text readable. */
    private static String stripTags(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        boolean inTag = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '<') {
                inTag = true;
            } else if (c == '>') {
                inTag = false;
            } else if (!inTag) {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String replace(String raw, String... placeholderPairs) {
        String result = raw;
        for (int i = 0; i + 1 < placeholderPairs.length; i += 2) {
            result = result.replace("<" + placeholderPairs[i] + ">", placeholderPairs[i + 1]);
        }
        return result;
    }
}
