package net.onelitefeather.lanius.sim.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.onelitefeather.lanius.sim.paper.RosterView.RosterEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaperTextsTest {

    private static final ServerFacts FACTS = new ServerFacts("1.21.11", 774, 1234, "a1b2c3d", "Lanius");

    private record FixedRoster(int online, int max, List<RosterEntry> entries) implements RosterView {
    }

    private static final RosterView ROSTER = new FixedRoster(3, 200, List.of(
            new RosterEntry("Bravo", "Spieler", NamedTextColor.GRAY, false, false, 30),
            new RosterEntry("Kaelin", "Owner", NamedTextColor.RED, true, false, 20),
            new RosterEntry("Charlie", "Spieler", NamedTextColor.GRAY, false, true, 40)));

    static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void versionTextFollowsThePaperFormat() {
        assertEquals("This server is running Paper version 1.21.11-1234-main@a1b2c3d (2026-10-07T12:00:00Z) "
                + "(Implementing API version 1.21.11-R0.1-SNAPSHOT)", plain(PaperTexts.version(FACTS)));
    }

    @Test
    void pluginsListsPaperPluginsThenBukkitPluginsWithTheCount() {
        assertEquals("Server Plugins (25):\n"
                + "Paper Plugins:\n"
                + "EssentialsX, EssentialsXChat, EssentialsXSpawn, LuckPerms, TAB, ViaVersion, ViaBackwards, "
                + "DecentHolograms, Chunky, spark\n"
                + "Bukkit Plugins:\n"
                + "Vault, WorldEdit, WorldGuard, CoreProtect, Multiverse-Core, ProtocolLib, PlaceholderAPI, "
                + "DiscordSRV, Citizens, Geyser-Spigot, floodgate, AuthMe, SkinsRestorer, GriefPrevention, mcMMO",
                plain(PaperTexts.plugins()));
    }

    @Test
    void pluginNamesAreGreenAndShowTheirVersionOnHover() {
        Component name = find(PaperTexts.plugins(), "WorldEdit").orElseThrow();

        assertEquals(NamedTextColor.GREEN, name.color(), "the plugin name is green");
        assertTrue(name.hoverEvent() != null, "hovering the name shows its version");
    }

    @Test
    void pluginVersionAnswersTheBukkitFormWithoutCase() {
        assertEquals("EssentialsX version 2.21.0\n"
                + "Description: The essential plugin for Minecraft servers\n"
                + "Website: https://essentialsx.net\n"
                + "Author(s): EssentialsX Team",
                plain(PaperTexts.pluginVersion("essentialsx").orElseThrow()));
    }

    @Test
    void pluginVersionIsEmptyForAnUnknownPlugin() {
        assertFalse(PaperTexts.pluginVersion("NoSuchPlugin").isPresent());
    }

    @Test
    void noSuchPluginNamesTheInput() {
        assertEquals("This server has no plugin named \"NoSuch\"", plain(PaperTexts.noSuchPlugin("NoSuch")));
    }

    @Test
    void tpsValuesStayBetween1985And20ForManySeeds() {
        for (int seed = 0; seed < 1000; seed++) {
            String text = plain(PaperTexts.tps(new Random(seed)));
            assertTrue(text.startsWith("TPS from last 1m, 5m, 15m: "), text);
            for (String value : text.substring("TPS from last 1m, 5m, 15m: ".length()).split(", ")) {
                double tps = Double.parseDouble(value);
                assertTrue(tps >= 19.85 && tps <= 20.0, "seed " + seed + " gave " + value);
            }
        }
    }

    @Test
    void tpsLineIsGreen() {
        assertEquals(NamedTextColor.GREEN, PaperTexts.tps(new Random(1)).color());
    }

    @Test
    void listCountIsTheOnlineCountOfTheRoster() {
        assertEquals("There are 3 out of maximum 200 players online.",
                plain(PaperTexts.list(ROSTER)).split("\n")[0]);
    }

    @Test
    void listCountUsesOnlineNotTheNumberOfEntries() {
        RosterView many = new FixedRoster(42, 200, List.of(
                new RosterEntry("Bravo", "Spieler", NamedTextColor.GRAY, false, false, 30)));

        assertEquals("There are 42 out of maximum 200 players online.",
                plain(PaperTexts.list(many)).split("\n")[0]);
    }

    @Test
    void listGroupsStaffFirstWithAfkMarkers() {
        assertEquals("There are 3 out of maximum 200 players online.\n"
                + "Owner: Kaelin\n"
                + "Spieler: Bravo, Charlie [AFK]",
                plain(PaperTexts.list(ROSTER)));
    }

    @Test
    void listCutsLongGroupLinesAndSaysHowManyNamesAreLeftOut() {
        List<RosterEntry> entries = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) {
            entries.add(new RosterEntry(String.format("Player%04d", i), "Spieler", NamedTextColor.GRAY,
                    false, false, 50));
        }
        String line = plain(PaperTexts.list(new FixedRoster(60, 200, entries))).split("\n")[1];

        assertTrue(line.startsWith("Spieler: Player0000, Player0001"), line);
        assertTrue(line.endsWith(", and 40 more"), line);
    }

    @Test
    void pingShowsTheLatency() {
        assertEquals("Pong! Your ping is 42 ms.", plain(PaperTexts.ping(42)));
    }

    @Test
    void helpPageShowsTheHeaderAndItsLines() {
        String[] lines = plain(PaperTexts.help(1)).split("\n");

        assertEquals("--- Showing help page 1 of 2 (/help <page>) ---", lines[0]);
        assertEquals("/version - Show the server version", lines[1]);
        assertEquals(9, lines.length);
    }

    @Test
    void helpPageIsClampedToTheLastPage() {
        assertEquals("--- Showing help page 2 of 2 (/help <page>) ---",
                plain(PaperTexts.help(99)).split("\n")[0]);
    }

    @Test
    void unknownCommandGivesPaperTheHereMarker() {
        assertEquals("Unknown or incomplete command, see below for error\n/nosuch<--[HERE]",
                plain(PaperTexts.unknownCommand("nosuch")));
    }

    @Test
    void noPermissionIsRedAndExact() {
        assertEquals("I'm sorry, but you do not have permission to perform this command. "
                + "Please contact the server administrators if you believe that this is in error.",
                plain(PaperTexts.noPermission()));
        assertEquals(NamedTextColor.RED, PaperTexts.noPermission().color());
    }

    @Test
    void teleportingSaysTeleporting() {
        assertEquals("Teleporting...", plain(PaperTexts.teleporting()));
    }

    @Test
    void tpaToAnOnlinePlayerSendsTheRequest() {
        assertEquals("Request sent to Bravo.", plain(PaperTexts.tpa("Bravo", true)));
    }

    @Test
    void tpaToAnUnknownPlayerIsAnEssentialsError() {
        assertEquals("Error: Player not found.", plain(PaperTexts.tpa("Nobody", false)));
    }

    @Test
    void homeWithoutAHomeSaysSo() {
        assertEquals("You do not have a home set.", plain(PaperTexts.homeNotSet()));
    }

    @Test
    void sethomeAnswersInGerman() {
        assertEquals("Zuhause \"home\" wurde gesetzt.", plain(PaperTexts.sethome("home")));
    }

    @Test
    void warpsListsTheWarps() {
        assertEquals("Warps: lobby, city, shop, pvp, farm, minigames", plain(PaperTexts.warps()));
    }

    @Test
    void unknownWarpIsNamedInLowerCase() {
        assertEquals("Warp \"nowhere\" does not exist.", plain(PaperTexts.warpMissing("NoWhere")));
    }

    @Test
    void actionShowsTheNameAndText() {
        assertEquals("* Kaelin waves", plain(PaperTexts.action("Kaelin", "waves")));
    }

    @Test
    void voteShowsFakeLinksOnReservedDomains() {
        assertEquals("Vote for the server:\n"
                + "1. https://vote1.feathercraft.example\n"
                + "2. https://vote2.feathercraft.example\n"
                + "3. https://vote3.feathercraft.example", plain(PaperTexts.vote()));
    }

    @Test
    void rulesAreListedInGerman() {
        assertEquals("Regeln\n"
                + "1. Sei respektvoll gegenüber allen Spielern.\n"
                + "2. Keine Beleidigungen, Werbung oder Spam im Chat.\n"
                + "3. Keine Cheat-Clients oder Exploits.\n"
                + "4. Den Anweisungen des Teams ist Folge zu leisten.", plain(PaperTexts.rules()));
    }

    /** Depth-first search for the child with exactly this text. */
    static Optional<Component> find(Component root, String text) {
        if (root instanceof TextComponent text1 && text1.content().equals(text)) {
            return Optional.of(root);
        }
        for (Component child : root.children()) {
            Optional<Component> found = find(child, text);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }
}
