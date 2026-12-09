package net.onelitefeather.lanius.sim.chat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Chat lines as Adventure components, in the style of LuckPerms (chat prefix) and EssentialsX (whispers). Texts are
 * literal: a {@code §} code in a visitor's text stays visible as typed. Ranks are passed as plain strings and colours,
 * so this class does not depend on other packages.
 */
public final class ChatFormat {

    private static final String TO_ME = " -> mir] ";
    private static final String FROM_ME = "[mir -> ";

    private ChatFormat() {
    }

    /** {@code [Mod] name » text}. An empty rank prefix gives {@code name » text}. */
    public static Component chat(String rankPrefix, NamedTextColor rankColor, String name, String text) {
        TextComponent.Builder line = Component.text();
        if (rankPrefix != null && !rankPrefix.isEmpty()) {
            line.append(Component.text("[" + rankPrefix + "] ", rankColor));
        }
        return line.append(Component.text(name))
                .append(Component.text(" » ", NamedTextColor.GRAY))
                .append(Component.text(text))
                .build();
    }

    /** A whisper received, in the {@code /msg} style: {@code [name -> mir] text}. */
    public static Component whisperFrom(String name, String text) {
        return Component.text("[" + name + TO_ME + text, NamedTextColor.LIGHT_PURPLE);
    }

    /** A whisper sent, in the {@code /msg} style: {@code [mir -> target] text}. */
    public static Component whisperTo(String target, String text) {
        return Component.text(FROM_ME + target + "] " + text, NamedTextColor.LIGHT_PURPLE);
    }

    /** Vanilla join message. */
    public static Component join(String name) {
        return Component.text(name + " joined the game", NamedTextColor.YELLOW);
    }

    /** Vanilla leave message. */
    public static Component quit(String name) {
        return Component.text(name + " left the game", NamedTextColor.YELLOW);
    }

    /** A server broadcast: {@code [serverName] text}, in gold. */
    public static Component broadcast(String serverName, String text) {
        return Component.text("[" + serverName + "] " + text, NamedTextColor.GOLD);
    }
}
