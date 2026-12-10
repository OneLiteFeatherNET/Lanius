package net.onelitefeather.lanius;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.instance.Instance;
import net.minestom.server.network.packet.client.login.ClientLoginStartPacket;
import net.minestom.server.network.packet.client.handshake.ClientHandshakePacket;
import net.minestom.server.network.packet.server.common.DisconnectPacket;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import net.minestom.server.network.packet.server.status.ResponsePacket;
import net.minestom.server.network.player.GameProfile;
import net.minestom.testing.Collector;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import net.onelitefeather.lanius.sim.population.PopulationCurve;
import net.onelitefeather.lanius.sim.population.Restart;
import net.onelitefeather.lanius.traffic.FakeSelectorProvider;
import net.onelitefeather.lanius.traffic.FakeSocketChannel;
import net.onelitefeather.lanius.traffic.LegacyRecognition;
import net.onelitefeather.lanius.traffic.ByteTally;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The daily restart in the honeypot: the countdown, the kick, the refusals during the downtime and the ramp. Every
 * test moves the injected clock by hand and ticks the server; nothing sleeps and no socket is opened.
 */
@EnvTest
class RestartBehaviourTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = LaniusConfig.DEFAULT_FAKE_SEED;
    private static final int CURRENT = net.minestom.server.MinecraftServer.PROTOCOL_VERSION;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 6);
    private static final Restart DAILY = new Restart(LocalTime.of(4, 0), BERLIN, SEED);
    private static final Instant RESTART = DAILY.instantOn(DATE);
    private static final Duration DOWNTIME_LENGTH = DAILY.downtimeOn(DATE);
    private static final Set<String> METRICS = Set.of("lanius.handshakes", "lanius.logins", "lanius.client_brands",
            "lanius.commands", "lanius.chat_messages", "lanius.payloads", "lanius.bytes",
            "lanius.simulation_interactions", "lanius.simulated_players");
    private static final Set<String> HANDSHAKE_KEYS = Set.of("intent", "protocol_version", "country");

    @Test
    void countdownLinesReachTheVisitorOncePerThreshold(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.minusSeconds(16 * 60));
        Joined visitor = join(env, "Countdown_01");
        Collector<SystemChatPacket> chat = visitor.connection().trackIncoming(SystemChatPacket.class);

        run(env, fixture, 16 * 60 - 1);

        List<String> countdown = plain(chat).stream().filter(line -> line.contains("Server-Neustart in")).toList();
        assertEquals(13, countdown.size(), "three minute lines and ten second lines: " + countdown);
        assertTrue(countdown.get(0).contains("15 Minuten") && countdown.get(0).contains("15 minutes"), countdown.get(0));
        assertTrue(countdown.get(12).contains("1 Sekunde"), countdown.get(12));
    }

    @Test
    void visitorIsKickedWithServerClosedAtTheRestartInstant(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.minusSeconds(1));
        Joined visitor = join(env, "Kicked_01");
        Collector<DisconnectPacket> kicks = visitor.connection().trackIncoming(DisconnectPacket.class);

        fixture.clock.setTo(RESTART);
        env.tick();

        assertTrue(plain(kicks.collect().stream().map(DisconnectPacket::message).toList()).contains("Server closed"),
                "the kick reason is Paper's shutdown message");
        assertFalse(visitor.player().isOnline(), "the visitor is disconnected at the restart");
    }

    @Test
    void statusPingDuringDowntimeGetsNoAnswerAndItsConnectionIsClosed(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.plusSeconds(1));
        FakeConnection client = new FakeConnection("198.51.100.9");

        HoneypotProtocolTest.ping(env, client, CURRENT);

        assertTrue(client.sent().stream().noneMatch(p -> p instanceof ResponsePacket), "no status is sent");
        assertFalse(client.isOnline(), "the connection is closed");
        var handshake = fixture.records("handshake").get(0);
        assertEquals(true, handshake.getAttributes().get(Fields.DOWNTIME), "the handshake carries lanius.downtime");
        assertEquals("status", handshake.getAttributes().get(Fields.INTENT));
    }

    @Test
    void loginDuringDowntimeIsRecordedWithDowntimeAndNotCountedAsALogin(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.plusSeconds(1));
        FakeConnection client = new FakeConnection("198.51.100.10");
        env.process().packetListener().processClientPacket(
                new ClientHandshakePacket(CURRENT, "example.org", 25565, ClientHandshakePacket.Intent.LOGIN), client);

        env.process().packetListener().processClientPacket(
                new ClientLoginStartPacket("Alice_01", UUID.nameUUIDFromBytes("Alice_01".getBytes(StandardCharsets.UTF_8))),
                client);

        assertEquals(true, fixture.records("login").get(0).getAttributes().get(Fields.DOWNTIME), "the login carries the downtime");
        assertEquals(0L, fixture.counter("lanius.logins"), "a refused login is not counted");
        assertFalse(client.isOnline(), "the connection is closed");
    }

    @Test
    void internalStatusProbeDuringDowntimeIsAnsweredAsBefore(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), SourceAddress::isPublic);
        fixture.clock.setTo(RESTART.plusSeconds(1));
        FakeConnection probe = new FakeConnection("10.0.0.5");

        HoneypotProtocolTest.ping(env, probe, CURRENT);

        assertTrue(probe.sent().stream().anyMatch(p -> p instanceof ResponsePacket),
                "the Kubernetes probe still gets its status");
        assertTrue(fixture.records("handshake").isEmpty(), "and the probe writes no record");
    }

    @Test
    void legacyPingDuringDowntimeWritesNothingAndIsRecordedWithDowntime(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.plusSeconds(1));
        SocketAddress remote = new InetSocketAddress("198.51.100.11", 40_000);
        FakeSocketChannel channel = new FakeSocketChannel(new FakeSelectorProvider(), remote);
        fixture.honeypot.accepts().accepted(channel, remote, new ByteTally());

        byte[] answer = fixture.honeypot.accepts().legacy().answer(LegacyRecognition.Kind.LEGACY_1_6, channel, remote);

        assertEquals(0, answer.length, "a legacy ping gets no answer during the downtime");
        assertEquals(true, fixture.records("handshake").get(0).getAttributes().get(Fields.DOWNTIME));
    }

    @Test
    void connectionsOutsideTheDowntimeCarryNoDowntimeAttribute(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.minusSeconds(3_600));

        HoneypotProtocolTest.ping(env, new FakeConnection("198.51.100.12"), CURRENT);

        assertNull(fixture.records("handshake").get(0).getAttributes().get(Fields.DOWNTIME), "absent outside the downtime");
    }

    @Test
    void hundredDowntimeConnectionsAddNoMetricNameAndNoLabel(Env env) {
        HoneypotFixture fixture = fixture(env, withoutSimulation(), PUBLIC);
        fixture.clock.setTo(RESTART.plusSeconds(1));

        for (int i = 1; i <= 100; i++) {
            HoneypotProtocolTest.ping(env, new FakeConnection("198.51.100." + (i + 20)), CURRENT);
        }

        Set<String> names = fixture.metrics.collectAllMetrics().stream()
                .map(metric -> metric.getName()).collect(Collectors.toSet());
        assertTrue(METRICS.containsAll(names), "no metric name beyond the contract: " + names);
        Set<String> keys = new HashSet<>();
        fixture.metrics.collectAllMetrics().stream()
                .filter(metric -> metric.getName().equals("lanius.handshakes"))
                .flatMap(metric -> metric.getLongSumData().getPoints().stream())
                .forEach(point -> point.getAttributes().forEach((key, value) -> keys.add(key.getKey())));
        assertTrue(HANDSHAKE_KEYS.containsAll(keys), "no label beyond the contract: " + keys);
        assertEquals(100, fixture.records("handshake").stream()
                .filter(record -> Boolean.TRUE.equals(record.getAttributes().get(Fields.DOWNTIME))).count(),
                "every one of the 100 connections is recorded with the downtime");
    }

    @Test
    void theRampCapsTheFakePlayersAfterTheDowntime(Env env) {
        HoneypotFixture fixture = fixture(env, simulated(), PUBLIC);
        Instant rampFive = RESTART.plus(DOWNTIME_LENGTH).plusSeconds(300);
        fixture.clock.setTo(rampFive);
        int curve = PopulationCurve.target(rampFive, BERLIN, SEED, 20, 100);

        int fakes = fixture.honeypot.simulation().fakeCount();

        assertEquals(Math.min(curve, (curve + 1) / 2), fakes,
                "five minutes into the ramp the count is capped at ceil(target / 2)");
    }

    @Test
    void noFakePlayerIsOnlineDuringTheDowntime(Env env) {
        HoneypotFixture fixture = fixture(env, simulated(), PUBLIC);
        fixture.clock.setTo(RESTART.plusSeconds(1));

        assertEquals(0, fixture.honeypot.simulation().fakeCount(), "the server is down: no fake player");
    }

    /** The clients of these tests are in-process, so every source is public here; the source filter has its own tests. */
    private static final Predicate<SocketAddress> PUBLIC = remote -> true;

    private static HoneypotFixture fixture(Env env, LaniusConfig config, Predicate<SocketAddress> publicSource) {
        return new HoneypotFixture(env, config, GeoLookup.NONE, publicSource);
    }

    private static LaniusConfig withoutSimulation() {
        return LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false"));
    }

    private static LaniusConfig simulated() {
        return LaniusConfig.from(Map.of());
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

    private static List<String> plain(Collector<SystemChatPacket> collector) {
        return collector.collect().stream().map(packet -> plain(packet.message())).toList();
    }

    private static List<String> plain(List<Component> components) {
        return components.stream().map(RestartBehaviourTest::plain).toList();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private record Joined(TestConnection connection, Player player) {
    }
}
