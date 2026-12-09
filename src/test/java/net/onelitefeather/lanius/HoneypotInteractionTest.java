package net.onelitefeather.lanius;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.network.packet.server.play.SystemChatPacket;
import net.minestom.server.network.player.GameProfile;
import net.minestom.testing.Collector;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The honeypot counts the command interactions of visitors. Each test has its own honeypot on a fresh process. */
@EnvTest
class HoneypotInteractionTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final String INTERACTIONS = "lanius.simulation_interactions";
    private static final String GAUGE = "lanius.simulated_players";
    private static final String UNKNOWN = "Unknown or incomplete command, see below for error";

    @Test
    void pluginsCommandCountsAsPluginsAndStillRecordsTheCommand(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined visitor = join(env, "Visitor_11");

        env.process().command().execute(visitor.player(), "pl");

        assertEquals(1L, fixture.counter(INTERACTIONS, "kind", "plugins"), "/pl is one plugins interaction");
        assertEquals(1, fixture.records("command").size(), "the command record is written as before");
    }

    @Test
    void operatorCommandCountsAsOpCommandAndKeepsItsAnswer(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined visitor = join(env, "Visitor_12");
        Collector<SystemChatPacket> replies = visitor.connection().trackIncoming(SystemChatPacket.class);

        env.process().command().execute(visitor.player(), "op");

        assertEquals(1L, fixture.counter(INTERACTIONS, "kind", "op_command"), "/op is one op_command interaction");
        assertTrue(plain(replies).stream().anyMatch(line -> line.startsWith(UNKNOWN)),
                "the visitor still gets the unknown-command answer");
    }

    @Test
    void luckPermsCommandCountsAsOpCommand(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined visitor = join(env, "Visitor_13");

        env.process().command().execute(visitor.player(), "lp user Example_12 info");

        assertEquals(1L, fixture.counter(INTERACTIONS, "kind", "op_command"), "/lp is one op_command interaction");
    }

    @Test
    void pluginsCommandIsNotCountedWithTheSimulationOff(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        Joined visitor = join(env, "Visitor_14");

        env.process().command().execute(visitor.player(), "pl");

        assertEquals(0L, fixture.counter(INTERACTIONS), "no interaction is counted without the simulation");
    }

    @Test
    void simulatedPlayersGaugeIsAbsentWithTheSimulationOff(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);

        assertFalse(fixture.metrics.collectAllMetrics().stream().anyMatch(metric -> metric.getName().equals(GAUGE)),
                "no series of the gauge exists while the simulation is off");
    }

    @Test
    void silentVisitorCommandIsNotCounted(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE, remote -> false);
        Joined visitor = join(env, "Probe_15");

        env.process().command().execute(visitor.player(), "pl");

        assertEquals(0L, fixture.counter(INTERACTIONS), "a command from a silent session is not counted");
    }

    @Test
    void publicVisitorCommandIsCounted(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Joined visitor = join(env, "Visitor_16");

        env.process().command().execute(visitor.player(), "pl");

        assertEquals(1L, fixture.counter(INTERACTIONS), "a command from a public visitor is counted");
    }

    private static LaniusConfig simulated() {
        return LaniusConfig.from(Map.of("LANIUS_FAKE_SEED", "7"));
    }

    private static Joined join(Env env, String name) {
        TestConnection connection = env.createConnection(new GameProfile(
                UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
        return new Joined(connection, connection.connect(env.createEmptyInstance(), SPAWN));
    }

    private static List<String> plain(Collector<SystemChatPacket> collector) {
        return collector.collect().stream()
                .map(packet -> PlainTextComponentSerializer.plainText().serialize(packet.message()))
                .collect(Collectors.toList());
    }

    private record Joined(TestConnection connection, Player player) {
    }
}
