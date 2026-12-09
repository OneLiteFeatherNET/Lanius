package net.onelitefeather.lanius;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;
import net.minestom.server.event.EventDispatcher;
import net.minestom.server.event.inventory.InventoryPreClickEvent;
import net.minestom.server.event.player.PlayerUseItemEvent;
import net.minestom.server.inventory.click.Click;
import net.minestom.server.instance.Instance;
import net.minestom.server.item.Material;
import net.minestom.server.item.ItemStack;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import net.minestom.server.network.player.GameProfile;
import net.minestom.server.entity.PlayerHand;
import net.minestom.server.network.packet.client.play.ClientChatMessagePacket;
import net.minestom.server.ping.Status;
import net.minestom.testing.Collector;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import io.opentelemetry.api.common.AttributeKey;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The honeypot with the simulated Paper server switched on. Every test builds its own honeypot on a fresh process
 * and moves the injected clock by hand; the tests never sleep.
 */
@EnvTest
class SimulationHoneypotTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final String UNKNOWN = "Unknown or incomplete command, see below for error";
    private static final String FULL = "Der Server ist gerade voll. Bitte versuche es später erneut.";
    private static final AttributeKey<String> SESSION_ID = AttributeKey.stringKey("lanius.session_id");
    private static final String[] COUNTERS = {
        "lanius.logins", "lanius.chat_messages", "lanius.commands", "lanius.client_brands"
    };

    @Test
    void fakePlayersAloneProduceNoSessionLogOrMetric(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);

        run(env, fixture, 90);

        assertTrue(fixture.honeypot.simulation().fakeCount() >= 20, "the population is online");
        assertTrue(fixture.records().isEmpty(), "fake players write no log record");
        for (String counter : COUNTERS) {
            assertEquals(0L, fixture.counter(counter), counter + " is not counted for fake players");
        }
        assertEquals(0, fixture.metrics.collectAllMetrics().stream()
                .filter(metric -> !metric.getName().equals("lanius.simulated_players"))
                .mapToInt(metric -> metric.getData().getPoints().size()).sum(),
                "no metric point changed, except the population gauge of the simulation");
    }

    @Test
    void visitorChatIsRecordedAndShownOnlyToThatVisitor(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined talker = join(env, "Talker_01");
        Joined listener = join(env, "Listener_01");
        Collector<SystemChatPacket> heard = listener.connection().trackIncoming(SystemChatPacket.class);
        Collector<SystemChatPacket> own = talker.connection().trackIncoming(SystemChatPacket.class);

        chat(env, talker, "zebra-marker-42");

        assertEquals(1, fixture.records("chat").size(), "the visitor's chat is recorded as before");
        assertEquals(1L, fixture.counter("lanius.chat_messages"));
        assertTrue(plain(heard).stream().noneMatch(line -> line.contains("zebra-marker-42")),
                "visitor text never reaches another client");
        assertTrue(plain(own).stream().anyMatch(line -> line.equals("[Spieler] Talker_01 » zebra-marker-42")),
                "the visitor sees its own line in the Spieler format");
    }

    @Test
    void opIsRecordedAndAnsweredWithTheUnknownCommandText(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined bot = join(env, "Bot_05");
        Collector<SystemChatPacket> replies = bot.connection().trackIncoming(SystemChatPacket.class);

        env.process().command().execute(bot.player(), "op");

        assertEquals("op", fixture.records("command").get(0).getAttributes().get(Fields.TEXT));
        assertTrue(plain(replies).stream().anyMatch(line -> line.startsWith(UNKNOWN)),
                "the visitor gets the unknown-command text");
    }

    @Test
    void loginPasswordStaysOutOfEveryRecordWithSimulationOn(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined bot = join(env, "Bot_06");
        Collector<SystemChatPacket> replies = bot.connection().trackIncoming(SystemChatPacket.class);

        env.process().command().execute(bot.player(), "login hunter2");

        assertEquals("login", fixture.records("command").get(0).getAttributes().get(Fields.TEXT));
        assertTrue(fixture.records().stream().noneMatch(r -> r.toString().contains("hunter2")));
        assertTrue(plain(replies).contains("Logged in successfully."), "the AuthMe reply is unchanged");
    }

    @Test
    void fakePlayersDoNotTakeAnAdmissionSlot(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of(
                "LANIUS_MAX_PLAYERS", "2", "LANIUS_FAKE_SEED", "7")), GeoLookup.NONE);
        assertTrue(fixture.honeypot.simulation().fakeCount() >= 20);

        Joined first = join(env, "First_01");
        Joined second = join(env, "Second_01");

        assertTrue(first.player().isOnline() && second.player().isOnline(),
                "two visitors fill the cap of two while the fake players take no slot");
    }

    @Test
    void visitorSpawnsInTheLobbyInAdventureModeWithTheCompass(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);

        Player visitor = joinLobby(env, fixture, "Lobby_01").player();

        assertEquals(fixture.honeypot.simulation().lobbyInstance(), visitor.getInstance());
        assertEquals(GameMode.ADVENTURE, visitor.getGameMode());
        assertEquals(Material.COMPASS, visitor.getInventory().getItemStack(0).material());
        assertEquals("Paper", MinecraftServer.getBrandName());
    }

    @Test
    void mentionedFakePlayerRepliesWithinEightSeconds(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        String fake = fixture.honeypot.simulation().fakeNames().get(0);
        Joined visitor = join(env, "Mention_01");
        Collector<SystemChatPacket> heard = visitor.connection().trackIncoming(SystemChatPacket.class);

        chat(env, visitor, "hey " + fake + " wo bist du");
        run(env, fixture, 9);

        assertTrue(plain(heard).stream().anyMatch(line -> line.contains(fake + " » ")),
                "the mentioned fake player answered in the public format");
    }

    @Test
    void publicQueryIsRecordedAsAQueryEventWithoutASessionId(Env env) throws Exception {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);

        fixture.honeypot.recordQuery(new InetSocketAddress(InetAddress.getByName("203.0.113.9"), 25565), "full");

        assertEquals(1, fixture.records("query").size());
        assertEquals("203.0.113.9", fixture.records("query").get(0).getAttributes().get(Fields.CLIENT_ADDRESS));
        assertEquals("stat", fixture.records("query").get(0).getAttributes().get(Fields.QUERY_KIND));
        assertNull(fixture.records("query").get(0).getAttributes().get(SESSION_ID));
        assertEquals(0L, fixture.counter("lanius.chat_messages"), "a query is not a chat metric");
    }

    @Test
    void privateQueryIsNotRecorded(Env env) throws Exception {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE, remote -> false);

        fixture.honeypot.recordQuery(new InetSocketAddress(InetAddress.getByName("10.0.0.9"), 25565), "handshake");

        assertTrue(fixture.records("query").isEmpty());
    }

    @Test
    void pingCountsFakePlayersPlusAdmittedVisitorsAndShowsPaper(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        int fakes = fixture.honeypot.simulation().fakeCount();

        Status status = fixture.honeypot.simulation().status(3);

        assertEquals(fakes + 3, status.playerInfo().onlinePlayers());
        assertEquals(200, status.playerInfo().maxPlayers());
        assertTrue(status.versionInfo().name().startsWith("Paper "));
        assertEquals(Math.min(12, fakes), status.playerInfo().sample().size());
    }

    @Test
    void selectorClickShowsTheConnectingThenTheFullMessageAndWritesNoRecord(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined visitor = join(env, "Selector_01");
        Collector<SystemChatPacket> connecting = visitor.connection().trackIncoming(SystemChatPacket.class);
        ItemStack compass = visitor.player().getInventory().getItemStack(0);

        EventDispatcher.call(new PlayerUseItemEvent(visitor.player(), PlayerHand.MAIN, compass, 0L));
        assertTrue(visitor.player().getOpenInventory() != null, "the server selector opens");
        InventoryPreClickEvent click = new InventoryPreClickEvent(visitor.player().getOpenInventory(),
                visitor.player(), new Click.Left(11));
        EventDispatcher.call(click);

        assertTrue(click.isCancelled(), "item moves are cancelled");
        assertTrue(plain(connecting).contains("Verbinde zu Survival\u2026"));
        Collector<SystemChatPacket> full = visitor.connection().trackIncoming(SystemChatPacket.class);
        run(env, fixture, 1);
        assertTrue(plain(full).contains(FULL), "after about a second the server reports that it is full");
        assertTrue(visitor.player().isOnline(), "the visitor stays in the lobby");
        assertTrue(fixture.records("command").isEmpty(), "the selector writes no record");
    }

    private static LaniusConfig simulated() {
        return LaniusConfig.from(Map.of("LANIUS_FAKE_SEED", "7"));
    }

    /** Moves the injected clock one second at a time and ticks the server twenty times per second. */
    private static void run(Env env, HoneypotFixture fixture, int seconds) {
        for (int second = 0; second < seconds; second++) {
            fixture.clock.advance(Duration.ofSeconds(1));
            for (int tick = 0; tick < 20; tick++) {
                env.tick();
            }
        }
    }

    private static Joined join(Env env, String name) {
        TestConnection connection = env.createConnection(new GameProfile(
                UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
        Instance instance = env.createEmptyInstance();
        return new Joined(connection, connection.connect(instance, SPAWN));
    }

    /** Joins through the honeypot's own lobby instance, as a real visitor would be placed. */
    private static Joined joinLobby(Env env, HoneypotFixture fixture, String name) {
        TestConnection connection = env.createConnection(new GameProfile(
                UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
        return new Joined(connection, connection.connect(fixture.honeypot.simulation().lobbyInstance(), SPAWN));
    }

    private static void chat(Env env, Joined sender, String message) {
        env.process().packetListener().processClientPacket(new ClientChatMessagePacket(
                message, 0L, 0L, null, 0, new BitSet(), (byte) 0), sender.player().getPlayerConnection());
    }

    private static List<String> plain(Collector<SystemChatPacket> collector) {
        return collector.collect().stream().map(packet -> plain(packet.message())).toList();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private record Joined(TestConnection connection, Player player) {
    }
}
