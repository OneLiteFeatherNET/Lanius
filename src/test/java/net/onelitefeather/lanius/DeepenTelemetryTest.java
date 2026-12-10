package net.onelitefeather.lanius;

import io.opentelemetry.sdk.logs.data.LogRecordData;
import net.minestom.server.MinecraftServer;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.onelitefeather.lanius.sim.population.Restart;
import net.onelitefeather.lanius.traffic.ByteTally;
import net.onelitefeather.lanius.traffic.FakeSelectorProvider;
import net.onelitefeather.lanius.traffic.FakeSocketChannel;
import net.onelitefeather.lanius.traffic.LegacyRecognition;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The attribute contract of the legacy pings and the downtime: what is added, and nothing else. */
@EnvTest
class DeepenTelemetryTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 6);
    private static final Instant RESTART = new Restart(LocalTime.of(4, 0), BERLIN, LaniusConfig.DEFAULT_FAKE_SEED)
            .instantOn(DATE);
    private static final Set<String> HANDSHAKE_KEYS = Set.of("lanius.event", "lanius.session_id", "client.address",
            "lanius.intent", "lanius.protocol_version", "lanius.server_address", "lanius.server_port", "geo.country",
            "geo.asn", "geo.as_org", "lanius.ping_kind", "lanius.downtime");
    private static final SocketAddress REMOTE = new InetSocketAddress("198.51.100.30", 40_000);

    @Test
    void legacyHandshakeRecordHasOnlyContractAttributes(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, remote -> true);
        legacy(fixture, LegacyRecognition.Kind.BETA);

        Set<String> keys = keysOf(fixture.records("handshake").get(0));

        assertTrue(HANDSHAKE_KEYS.containsAll(keys), "a legacy handshake carries no attribute outside the contract: " + keys);
        assertFalse(keys.contains("lanius.downtime"), "and no downtime attribute outside the downtime");
        assertNull(fixture.records("handshake").get(0).getAttributes().get(Fields.PROTOCOL_VERSION),
                "a legacy ping has no protocol version");
    }

    @Test
    void theDowntimeAddsOnlyTheDowntimeAttributeToTheNormalStatusRecord(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, remote -> true);
        fixture.clock.setTo(RESTART.minusSeconds(3_600));
        HoneypotProtocolTest.ping(env, new FakeConnection("198.51.100.31"), MinecraftServer.PROTOCOL_VERSION);
        fixture.clock.setTo(RESTART.plusSeconds(1));

        HoneypotProtocolTest.ping(env, new FakeConnection("198.51.100.32"), MinecraftServer.PROTOCOL_VERSION);

        Set<String> outside = keysOf(fixture.records("handshake").get(0));
        Set<String> during = keysOf(fixture.records("handshake").get(1));
        Set<String> added = new HashSet<>(during);
        added.removeAll(outside);
        assertEquals(Set.of("lanius.downtime"), added, "the downtime adds exactly one attribute");
    }

    @Test
    void legacyAndDowntimeRecordsCarryNoTextOrPassword(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, remote -> true);
        fixture.clock.setTo(RESTART.plusSeconds(1));

        legacy(fixture, LegacyRecognition.Kind.LEGACY_1_4);

        for (LogRecordData record : fixture.records()) {
            Set<String> keys = keysOf(record);
            assertFalse(keys.contains("lanius.text"), "no text attribute in a legacy or downtime record: " + keys);
            assertFalse(keys.contains("lanius.command"), "no command attribute in a legacy or downtime record: " + keys);
        }
    }

    private static void legacy(HoneypotFixture fixture, LegacyRecognition.Kind kind) {
        FakeSocketChannel channel = new FakeSocketChannel(new FakeSelectorProvider(), REMOTE);
        fixture.honeypot.accepts().accepted(channel, REMOTE, new ByteTally());
        fixture.honeypot.accepts().legacy().answer(kind, channel, REMOTE);
    }

    private static Set<String> keysOf(LogRecordData record) {
        return record.getAttributes().asMap().keySet().stream()
                .map(key -> key.getKey())
                .collect(Collectors.toSet());
    }

}
