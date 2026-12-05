package net.onelitefeather.lanius;

import java.util.Locale;
import java.util.Set;

/** Reduces a command to its name, and to the allowlisted names that get their own counter value. */
final class CommandNormalizer {

    private static final Set<String> ALLOWLIST = Set.of(
            "op", "deop", "pl", "plugins", "ver", "version", "about", "help", "login", "l", "register", "reg",
            "gamemode", "gm", "give", "kill", "ban", "kick", "stop", "reload", "rl", "lp", "luckperms", "pex",
            "sudo", "execute", "fill", "setblock", "tp", "whitelist", "say", "me", "msg");

    private CommandNormalizer() {
    }

    /** First token, lower case, without a leading slash and without a namespace prefix. */
    static String name(String text) {
        String stripped = text == null ? "" : text.strip();
        if (stripped.startsWith("/")) {
            stripped = stripped.substring(1);
        }
        int space = stripped.indexOf(' ');
        String token = (space < 0 ? stripped : stripped.substring(0, space)).toLowerCase(Locale.ROOT);
        return token.substring(token.lastIndexOf(':') + 1);
    }

    /** The name if it is allowlisted, otherwise {@code other}. */
    static String normalize(String text) {
        String name = name(text);
        return ALLOWLIST.contains(name) ? name : "other";
    }
}
