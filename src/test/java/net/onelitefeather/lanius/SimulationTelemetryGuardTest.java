package net.onelitefeather.lanius;

import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.network.packet.client.play.ClientChatMessagePacket;
import net.minestom.server.network.player.GameProfile;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the telemetry of a crowded simulation: a hundred fake players and one visitor. Each test has its own honeypot
 * on a fresh process and moves the injected clock by hand.
 */
@EnvTest
class SimulationTelemetryGuardTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final Set<String> SIMULATION_METRICS = Set.of("lanius.simulated_players",
            "lanius.simulation_interactions");

    @Test
    void onlyTheTwoAggregatesDescribeTheSimulation(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, crowded(), GeoLookup.NONE);
        Player visitor = join(env, "Guard_01");
        env.process().command().execute(visitor, "pl");
        run(env, fixture, 90);

        assertTrue(fixture.honeypot.simulation().fakeCount() >= 100, "the crowd is online");
        Set<String> names = fixture.metrics.collectAllMetrics().stream()
                .map(metric -> metric.getName())
                .filter(name -> name.startsWith("lanius.simulat"))
                .collect(Collectors.toSet());
        assertEquals(SIMULATION_METRICS, names, "the two aggregates are the only simulation metrics");
    }

    @Test
    void noMetricNameOrAttributeCarriesAFakePlayersName(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, crowded(), GeoLookup.NONE);
        Player visitor = join(env, "Guard_02");
        env.process().command().execute(visitor, "pl");
        run(env, fixture, 90);

        List<String> values = allMetricStrings(fixture);
        for (String fake : fixture.honeypot.simulation().fakeNames()) {
            assertTrue(values.stream().noneMatch(value -> value.contains(fake)),
                    "no metric name or attribute value may carry the fake player " + fake);
        }
    }

    @Test
    void fakeChatAndScriptedReplyWriteNoChatRecord(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, crowded(), GeoLookup.NONE);
        run(env, fixture, 90);
        assertTrue(fixture.records("chat").isEmpty(), "fake chat writes no chat record");

        Player visitor = join(env, "Guard_03");
        chat(env, visitor, "hey " + fixture.honeypot.simulation().fakeNames().get(0));
        run(env, fixture, 10);

        assertEquals(1, fixture.records("chat").size(),
                "the visitor's line is the only chat record, the scripted reply writes none");
    }

    private static LaniusConfig crowded() {
        return LaniusConfig.from(Map.of("LANIUS_FAKE_SEED", "7", "LANIUS_FAKE_MIN", "100", "LANIUS_FAKE_MAX", "100"));
    }

    private static Player join(Env env, String name) {
        TestConnection connection = env.createConnection(new GameProfile(
                UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
        return connection.connect(env.createEmptyInstance(), SPAWN);
    }

    private static void chat(Env env, Player sender, String message) {
        env.process().packetListener().processClientPacket(new ClientChatMessagePacket(
                message, 0L, 0L, null, 0, new BitSet(), (byte) 0), sender.getPlayerConnection());
    }

    private static void run(Env env, HoneypotFixture fixture, int seconds) {
        for (int second = 0; second < seconds; second++) {
            fixture.clock.advance(Duration.ofSeconds(1));
            for (int tick = 0; tick < 20; tick++) {
                env.tick();
            }
        }
    }

    /** Every metric name and every attribute value of every point, as text. */
    private static List<String> allMetricStrings(HoneypotFixture fixture) {
        List<String> values = new ArrayList<>();
        fixture.metrics.collectAllMetrics().forEach(metric -> {
            values.add(metric.getName());
            metric.getData().getPoints().forEach(point ->
                    point.getAttributes().forEach((key, value) -> values.add(String.valueOf(value))));
        });
        return values;
    }
}
