package net.onelitefeather.lanius.sim.chat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatFormatTest {

    /** Concatenates the text of a component tree, ignoring styles. */
    static String plain(Component component) {
        StringBuilder out = new StringBuilder();
        if (component instanceof TextComponent text) {
            out.append(text.content());
        }
        for (Component child : component.children()) {
            out.append(plain(child));
        }
        return out.toString();
    }

    @Test
    void chatRendersBracketedRankNameAndText() {
        assertEquals("[Mod] Anna » hallo", plain(ChatFormat.chat("Mod", NamedTextColor.RED, "Anna", "hallo")));
    }

    @Test
    void chatWithDefaultRankRendersSpielerPrefix() {
        assertEquals("[Spieler] Bob_1 » gg", plain(ChatFormat.chat("Spieler", NamedTextColor.GRAY, "Bob_1", "gg")));
    }

    @Test
    void chatWithoutRankOmitsTheBrackets() {
        assertEquals("Anna » hallo", plain(ChatFormat.chat("", NamedTextColor.WHITE, "Anna", "hallo")));
    }

    @Test
    void chatRankPrefixIsColoredWithTheGivenColor() {
        Component chat = ChatFormat.chat("VIP", NamedTextColor.GOLD, "Anna", "hallo");
        assertEquals(NamedTextColor.GOLD, chat.children().get(0).color());
    }

    @Test
    void chatTextIsLiteralAndKeepsFormattingCodesAsText() {
        assertEquals("Anna » §kx", plain(ChatFormat.chat("", NamedTextColor.WHITE, "Anna", "§kx")));
    }

    @Test
    void whisperFromRendersEssentialsStyleWithGermanMir() {
        assertEquals("[Anna -> mir] hi", plain(ChatFormat.whisperFrom("Anna", "hi")));
    }

    @Test
    void whisperToRendersEssentialsStyleWithGermanMir() {
        assertEquals("[mir -> Bob] hi", plain(ChatFormat.whisperTo("Bob", "hi")));
    }

    @Test
    void joinUsesVanillaWording() {
        assertEquals("Anna joined the game", plain(ChatFormat.join("Anna")));
    }

    @Test
    void quitUsesVanillaWording() {
        assertEquals("Anna left the game", plain(ChatFormat.quit("Anna")));
    }

    @Test
    void joinIsVanillaYellow() {
        assertEquals(NamedTextColor.YELLOW, ChatFormat.join("Anna").color());
    }

    @Test
    void broadcastIsPrefixedWithTheServerNameAndGold() {
        Component broadcast = ChatFormat.broadcast("Lanius", "Server-Neustart heute um 4 Uhr.");
        assertEquals("[Lanius] Server-Neustart heute um 4 Uhr.", plain(broadcast));
        assertEquals(NamedTextColor.GOLD, broadcast.color());
    }
}
