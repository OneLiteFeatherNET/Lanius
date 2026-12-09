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
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The simulation metrics carry no visitor or fake player data, and no password. Each test has its own honeypot. */
@EnvTest
class SimulationPrivacyTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final String INTERACTIONS = "lanius.simulation_interactions";
    private static final String VISITOR = "Privacy_01";

    @Test
    void visitorNameAndFakeNameInChatNeverAppearInMetrics(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Player visitor = join(env, VISITOR);
        String fake = fixture.honeypot.simulation().fakeNames().get(0);

        chat(env, visitor, "hey " + fake + " bist du da");

        assertEquals(1L, fixture.counter(INTERACTIONS, "kind", "mention"), "the mention is counted, so the check is not vacuous");
        List<String> values = allMetricStrings(fixture);
        assertTrue(values.stream().noneMatch(value -> value.contains(fake)), "no metric carries the fake player's name");
        assertTrue(values.stream().noneMatch(value -> value.contains(VISITOR)), "no metric carries the visitor's name");
    }

    @Test
    void loginAndRegisterAreNeverCountedAndPasswordsStayOut(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE);
        Player visitor = join(env, "Privacy_02");

        env.process().command().execute(visitor, "login hunter2");
        env.process().command().execute(visitor, "register hunter2 hunter2");

        assertEquals(0L, fixture.counter(INTERACTIONS), "/login and /register are not interaction kinds");
        assertTrue(allMetricStrings(fixture).stream().noneMatch(value -> value.contains("hunter2")),
                "no password text appears in any metric");
    }

    private static LaniusConfig simulated() {
        return LaniusConfig.from(Map.of("LANIUS_FAKE_SEED", "7"));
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
