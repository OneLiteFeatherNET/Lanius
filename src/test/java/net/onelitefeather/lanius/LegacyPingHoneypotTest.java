package net.onelitefeather.lanius;

import net.minestom.server.MinecraftServer;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.onelitefeather.lanius.traffic.FakeSelectorProvider;
import net.onelitefeather.lanius.traffic.FakeSocketChannel;
import net.onelitefeather.lanius.traffic.LegacyHandler;
import net.onelitefeather.lanius.traffic.LegacyRecognition;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The legacy answers of the honeypot, asked through the handler that the accepted sockets are wired to. */
@EnvTest
class LegacyPingHoneypotTest {

    private static final SocketAddress PUBLIC = new InetSocketAddress("198.51.100.20", 40_000);
    private static final SocketAddress INTERNAL = new InetSocketAddress("10.0.0.5", 40_000);

    @Test
    void betaPingIsAnsweredWithTheConfiguredMotdAndMaximum(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, remote -> true);

        byte[] answer = legacy(fixture, LegacyRecognition.Kind.BETA, PUBLIC);

        String text = kickText(answer);
        assertTrue(text.startsWith("Welcome to our server§"), "the beta answer starts with the MOTD: " + text);
        assertTrue(text.endsWith("§" + LaniusConfig.DEFAULT_MAX_PLAYERS), "the beta answer ends with the maximum: " + text);
    }

    @Test
    void oneFourAnswerNamesPaperWithTheProtocolVersion(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE, remote -> true);

        String text = kickText(legacy(fixture, LegacyRecognition.Kind.LEGACY_1_4, PUBLIC));

        assertTrue(text.contains("Paper " + MinecraftServer.VERSION_NAME), "the 1.4 answer names Paper: " + text);
        assertTrue(text.contains("\0" + MinecraftServer.PROTOCOL_VERSION + "\0"), "the 1.4 answer carries the protocol: " + text);
    }

    @Test
    void legacyOnlineCountEqualsTheModernStatusAtTheSameInstant(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, simulated(), GeoLookup.NONE, remote -> true);
        int modern = fixture.honeypot.simulation().status(0).playerInfo().onlinePlayers();

        String text = kickText(legacy(fixture, LegacyRecognition.Kind.LEGACY_1_6, PUBLIC));

        String[] fields = text.split("\0");
        assertEquals(String.valueOf(modern), fields[4], "the legacy count must equal the modern count: " + text);
    }

    @Test
    void legacyPingIsRecordedAsAHandshakeWithIntentLegacyAndItsKind(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, remote -> true);

        legacy(fixture, LegacyRecognition.Kind.LEGACY_1_4, PUBLIC);

        var handshake = fixture.records("handshake").get(0);
        assertEquals("legacy", handshake.getAttributes().get(Fields.INTENT), "the intent of a legacy ping is legacy");
        assertEquals("legacy_1_4", handshake.getAttributes().get(Fields.PING_KIND), "the ping kind is the bounded name");
        assertEquals(null, handshake.getAttributes().get(Fields.PROTOCOL_VERSION), "a legacy ping has no protocol version");
        assertEquals("198.51.100.20", handshake.getAttributes().get(Fields.CLIENT_ADDRESS));
    }

    @Test
    void legacyPingCountsOneHandshakeUnderTheLegacyProtocolLabel(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, remote -> true);

        legacy(fixture, LegacyRecognition.Kind.BETA, PUBLIC);

        assertEquals(1L, fixture.counter("lanius.handshakes", "intent", "legacy"));
        assertEquals(1L, fixture.counter("lanius.handshakes", "protocol_version", "legacy"));
    }

    @Test
    void legacyPingFromAnInternalSourceIsAnsweredButNotRecorded(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")),
                GeoLookup.NONE, SourceAddress::isPublic);

        byte[] answer = legacy(fixture, LegacyRecognition.Kind.BETA, INTERNAL);

        assertTrue(answer.length > 0, "a probe from an internal address is answered as before");
        assertTrue(fixture.records("handshake").isEmpty(), "and it writes no record");
    }

    private static byte[] legacy(HoneypotFixture fixture, LegacyRecognition.Kind kind, SocketAddress remote) {
        LegacyHandler handler = fixture.honeypot.accepts().legacy();
        FakeSocketChannel channel = new FakeSocketChannel(new FakeSelectorProvider(), remote);
        fixture.honeypot.accepts().accepted(channel, remote, new net.onelitefeather.lanius.traffic.ByteTally());
        return handler.answer(kind, channel, remote);
    }

    /** The text of a 0xFF kick packet: the id, a big-endian length in UTF-16 units, then UTF-16BE text. */
    private static String kickText(byte[] packet) {
        assertEquals(0xFF, packet[0] & 0xFF, "a legacy answer is a kick packet");
        int units = ((packet[1] & 0xFF) << 8) | (packet[2] & 0xFF);
        return new String(packet, 3, units * 2, StandardCharsets.UTF_16BE);
    }

    private static LaniusConfig simulated() {
        return LaniusConfig.from(Map.of("LANIUS_FAKE_SEED", "7"));
    }
}
