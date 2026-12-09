package net.onelitefeather.lanius.sim.paper;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.command.builder.Command;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.event.player.PlayerCommandEvent;
import net.minestom.server.instance.Instance;
import net.minestom.server.network.packet.server.play.DeclareCommandsPacket;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import net.minestom.testing.Collector;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import net.onelitefeather.lanius.sim.paper.RosterView.RosterEntry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each test gets its own Env, so each test has its own command manager, connections and sink. */
@EnvTest
class PaperCommandsTest {

    private static final ServerFacts FACTS = new ServerFacts("1.21.11", 774, 1234, "a1b2c3d", "Lanius");
    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final String UNKNOWN = "Unknown or incomplete command, see below for error\n";
    private static final RosterView ROSTER = new RosterView() {
        @Override
        public int online() {
            return 3;
        }

        @Override
        public int max() {
            return 200;
        }

        @Override
        public List<RosterEntry> entries() {
            return List.of(
                    new RosterEntry("Kaelin", "Owner", NamedTextColor.RED, true, false, 20),
                    new RosterEntry("Bravo", "Spieler", NamedTextColor.GRAY, false, false, 30),
                    new RosterEntry("Charlie", "Spieler", NamedTextColor.GRAY, false, true, 40));
        }
    };

    /** Records what the honeypot would forward to a fake player. */
    private static final class RecordingSink implements PaperCommands.WhisperSink {
        final List<String> whispers = new ArrayList<>();
        final List<String> replies = new ArrayList<>();

        @Override
        public void whisper(Player from, String target, String text) {
            whispers.add(target + "|" + text);
        }

        @Override
        public void reply(Player from, String text) {
            replies.add(text);
        }
    }

    private record Visitor(Env env, Player player, TestConnection connection, RecordingSink sink) {

        /** Runs one command line as the client sends it (without the slash) and returns the replies as text. */
        String run(String input) {
            Collector<SystemChatPacket> chat = connection.trackIncoming(SystemChatPacket.class);
            env.process().command().execute(player, input);
            env.tick();
            return chat.collect().stream()
                    .map(packet -> PlainTextComponentSerializer.plainText().serialize(packet.message()))
                    .collect(Collectors.joining("\n"));
        }

        /** Every command name in the tree the client receives for this visitor. */
        List<String> treeNames() {
            DeclareCommandsPacket tree = env.process().command().createDeclareCommandsPacket(player);
            return tree.nodes().stream().map(node -> node.name).filter(name -> name != null).toList();
        }
    }

    private static Visitor visitor(Env env) {
        Instance instance = env.createFlatInstance();
        RecordingSink sink = new RecordingSink();
        new PaperCommands(FACTS, () -> ROSTER, player -> { }, sink, new Random(7))
                .register(env.process().command());
        TestConnection connection = env.createConnection();
        Player player = connection.connect(instance, SPAWN);
        return new Visitor(env, player, connection, sink);
    }

    @Test
    void versionAnswersWithThePaperText(Env env) {
        assertEquals("This server is running Paper version 1.21.11-1234-main@a1b2c3d (2026-10-07T12:00:00Z) "
                + "(Implementing API version 1.21.11-R0.1-SNAPSHOT)", visitor(env).run("version"));
    }

    @Test
    void versionWithAPluginNameAnswersThePluginVersion(Env env) {
        assertEquals("WorldEdit version 7.3.9", visitor(env).run("version WorldEdit").split("\n")[0]);
    }

    @Test
    void plAliasListsTheTwentyFivePlugins(Env env) {
        assertEquals("Server Plugins (25):", visitor(env).run("pl").split("\n")[0]);
    }

    @Test
    void listCountsTheRoster(Env env) {
        assertEquals("There are 3 out of maximum 200 players online.", visitor(env).run("list").split("\n")[0]);
    }

    @Test
    void msgCallsTheWhisperSink(Env env) {
        Visitor visitor = visitor(env);

        visitor.run("msg Bravo hallo du");

        assertEquals(List.of("Bravo|hallo du"), visitor.sink().whispers);
    }

    @Test
    void replyCallsTheWhisperSink(Env env) {
        Visitor visitor = visitor(env);

        visitor.run("r danke");

        assertEquals(List.of("danke"), visitor.sink().replies);
    }

    @Test
    void operatorCommandIsHiddenFromTheVisitorTree(Env env) {
        assertFalse(visitor(env).treeNames().contains("op"), "op must not be in the tree of a visitor");
    }

    @Test
    void everyHiddenCommandIsAbsentFromTheVisitorTree(Env env) {
        Visitor visitor = visitor(env);
        List<String> tree = visitor.treeNames();
        List<String> hidden = new ArrayList<>(PaperCommands.OPERATOR_COMMANDS);
        SimulatedPlugin.all().forEach(plugin -> plugin.commands().stream()
                .filter(command -> command.access() == SimulatedPlugin.Access.HIDDEN)
                .forEach(command -> hidden.add(command.name())));

        for (String name : hidden) {
            assertFalse(tree.contains(name), name + " must not be in the tree of a visitor");
        }
    }

    @Test
    void authMeLoginIsListedInTheVisitorTree(Env env) {
        assertTrue(visitor(env).treeNames().contains("login"));
    }

    @Test
    void operatorCommandAnswersUnknownCommand(Env env) {
        assertEquals(UNKNOWN + "/op Kaelin<--[HERE]", visitor(env).run("op Kaelin"));
    }

    @Test
    void hiddenPluginCommandsAnswerTheirDenialOrUnknownCommand(Env env) {
        Visitor visitor = visitor(env);
        for (SimulatedPlugin plugin : SimulatedPlugin.all()) {
            for (SimulatedPlugin.PluginCommand command : plugin.commands()) {
                if (command.access() != SimulatedPlugin.Access.HIDDEN) {
                    continue;
                }
                String expected = command.denial() != null ? command.denial()
                        : UNKNOWN + "/" + command.name() + "<--[HERE]";
                assertEquals(expected, visitor.run(command.name()),
                        plugin.name() + " " + command.name());
            }
        }
    }

    @Test
    void luckPermsAnswersNoPermission(Env env) {
        assertEquals(PlainTextComponentSerializer.plainText().serialize(PaperTexts.noPermission()),
                visitor(env).run("lp"));
    }

    @Test
    void operatorAttemptsStillReachPlayerCommandEvent(Env env) {
        List<String> seen = new ArrayList<>();
        env.process().eventHandler().addListener(PlayerCommandEvent.class, event -> seen.add(event.getCommand()));
        Visitor visitor = visitor(env);

        visitor.run("op Kaelin");
        visitor.run("gamemode creative");

        assertEquals(List.of("op Kaelin", "gamemode creative"), seen);
    }

    @Test
    void bukkitNamespaceRunsVersion(Env env) {
        assertEquals("This server is running Paper version 1.21.11-1234-main@a1b2c3d (2026-10-07T12:00:00Z) "
                + "(Implementing API version 1.21.11-R0.1-SNAPSHOT)", visitor(env).run("bukkit:version"));
    }

    @Test
    void minecraftNamespaceRunsList(Env env) {
        assertEquals("There are 3 out of maximum 200 players online.",
                visitor(env).run("minecraft:list").split("\n")[0]);
    }

    @Test
    void essentialsNamespaceRunsSpawn(Env env) {
        assertEquals("Teleporting...", visitor(env).run("essentials:spawn"));
    }

    @Test
    void mcMMOStatsAnswerWithPowerLevel(Env env) {
        assertEquals("Power Level: 412", visitor(env).run("mcstats"));
    }

    @Test
    void griefPreventionClaimsListSaysNoClaims(Env env) {
        assertEquals("You don't have any claims.", visitor(env).run("claimslist"));
    }

    @Test
    void skinsRestorerSaysSkinsOnlyChangeInSurvival(Env env) {
        assertEquals("Skins können nur im Überlebensmodus geändert werden.", visitor(env).run("skin"));
    }

    @Test
    void discordAnswersAnInviteOnThePlaceholderLinkFromTheServerName(Env env) {
        assertEquals("Join our Discord: https://discord.example/lanius", visitor(env).run("discord"));
    }
}
