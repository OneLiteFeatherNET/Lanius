package net.onelitefeather.lanius;

import io.opentelemetry.sdk.metrics.data.MetricData;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.network.packet.client.handshake.ClientHandshakePacket;
import net.minestom.server.network.packet.client.handshake.ClientHandshakePacket.Intent;
import net.minestom.server.network.packet.client.login.ClientLoginStartPacket;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.onelitefeather.lanius.wire.Frames;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnvTest
class HoneypotLoginTest {

    private static final int CURRENT = MinecraftServer.PROTOCOL_VERSION;
    private static final int FOREIGN = 999_999;
    private static final int LOGIN_INTENT = 2;
    private static final UUID STEVE_OFFLINE = UUID.fromString("5627dd98-e6be-3c21-b8a8-e92344183641");
    private static final UUID STEVE_PREMIUM = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void foreignHandshakeIsNotRefusedBeforeLoginStart(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection client = new FakeConnection("198.51.100.9");

        Frames.feed(env.process(), client, Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT));

        assertTrue(client.sent().isEmpty(), "no kick may precede the LoginStart: " + client.sent());
        assertTrue(client.isOnline(), "the connection must stay open for the LoginStart");
        assertTrue(fixture.records("login").isEmpty(), "no login is recorded before a LoginStart");
    }

    @Test
    void foreignLoginStartIsRecordedWithNameAndUuidBeforeTheOutdatedKick(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection client = new FakeConnection("198.51.100.9");

        Frames.feed(env.process(), client,
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.loginStart("Steve", STEVE_OFFLINE));

        assertEquals(1, fixture.records("login").size(), "exactly one login per attempt");
        var attributes = fixture.records("login").get(0).getAttributes();
        assertEquals("Steve", attributes.get(Fields.USERNAME));
        assertEquals(STEVE_OFFLINE.toString(), attributes.get(Fields.CLIENT_UUID));
        assertEquals("offline", attributes.get(Fields.CLIENT_UUID_KIND));
        assertTrue(kickText(client).contains("Outdated client"), kickText(client));
    }

    @Test
    void foreignLoginRecordsShareTheSessionOfTheirHandshake(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);

        Frames.feed(env.process(), new FakeConnection("198.51.100.9"),
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.loginStart("Steve", STEVE_PREMIUM));

        Object handshakeSession = fixture.records("handshake").get(0).getAttributes().get(Fields.SESSION_ID);
        Object loginSession = fixture.records("login").get(0).getAttributes().get(Fields.SESSION_ID);
        assertEquals(handshakeSession, loginSession, "the login must belong to the session of its handshake");
    }

    @Test
    void premiumUuidIsClassifiedOther(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);

        Frames.feed(env.process(), new FakeConnection("198.51.100.9"),
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.loginStart("Steve", STEVE_PREMIUM));

        assertEquals("other", fixture.records("login").get(0).getAttributes().get(Fields.CLIENT_UUID_KIND));
    }

    @Test
    void protocolWithoutUuidRecordsTheNameAndNoClientUuid(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);

        Frames.feed(env.process(), new FakeConnection("198.51.100.9"),
                Frames.handshake(47, "example.org", 25565, LOGIN_INTENT),
                Frames.loginStart("Steve", null));

        var attributes = fixture.records("login").get(0).getAttributes();
        assertEquals("Steve", attributes.get(Fields.USERNAME));
        assertNull(attributes.get(Fields.CLIENT_UUID), "protocol 47 carries no UUID that is read");
        assertNull(attributes.get(Fields.CLIENT_UUID_KIND));
    }

    @Test
    void firstPacketThatIsNotLoginStartIsKickedWithoutAnyLoginRecord(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection client = new FakeConnection("198.51.100.9");

        Frames.feed(env.process(), client,
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.loginAcknowledged());

        assertTrue(fixture.records("login").isEmpty(), "a packet that is not LoginStart records no login");
        assertTrue(kickText(client).contains("Outdated client"), kickText(client));
    }

    @Test
    void malformedForeignLoginStartRecordsEmptyNameAndDisconnectsWithoutOutdatedMessage(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection client = new FakeConnection("198.51.100.9");
        byte[] declaresTwoThousandBytes = Frames.concat(Frames.varInt(2000), new byte[]{'S', 't'});

        Frames.feed(env.process(), client,
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.raw(0x00, declaresTwoThousandBytes));

        var attributes = fixture.records("login").get(0).getAttributes();
        assertEquals("", attributes.get(Fields.USERNAME), "an incomplete name is recorded as empty");
        assertFalse(client.isOnline(), "the malformed client must be disconnected");
        assertTrue(client.sent().isEmpty(), "a malformed frame is not an outdated client: " + client.sent());
    }

    @Test
    void malformedForeignLoginDoesNotStopTheStatusOfOtherClients(Env env) {
        new HoneypotFixture(env);
        FakeConnection broken = new FakeConnection("198.51.100.9");
        FakeConnection status = new FakeConnection("198.51.100.8");
        byte[] declaresTwoThousandBytes = Frames.concat(Frames.varInt(2000), new byte[]{'S', 't'});

        Frames.feed(env.process(), broken,
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.raw(0x00, declaresTwoThousandBytes));
        HoneypotProtocolTest.ping(env, status, CURRENT);

        assertTrue(status.sent().stream().anyMatch(p -> p instanceof net.minestom.server.network.packet.server.status.ResponsePacket),
                "a status request from another client must still be answered");
    }

    @Test
    void emptyNameOnSupportedVersionIsRecordedAndRefusedAsInvalidUsername(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection client = new FakeConnection("198.51.100.9");
        env.process().packetListener().processClientPacket(
                new ClientHandshakePacket(CURRENT, "example.org", 25565, Intent.LOGIN), client);

        env.process().packetListener().processClientPacket(new ClientLoginStartPacket("", STEVE_OFFLINE), client);

        assertEquals("", fixture.records("login").get(0).getAttributes().get(Fields.USERNAME),
                "an empty name is recorded as the empty string");
        assertTrue(kickText(client).contains("Invalid username"), kickText(client));
    }

    @Test
    void supportedLoginStartRecordsNameUuidAndKind(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection client = new FakeConnection("198.51.100.6");
        env.process().packetListener().processClientPacket(
                new ClientHandshakePacket(CURRENT, "example.org", 25565, Intent.LOGIN), client);

        env.process().packetListener().processClientPacket(new ClientLoginStartPacket("Steve", STEVE_OFFLINE), client);

        var attributes = fixture.records("login").get(0).getAttributes();
        assertEquals("Steve", attributes.get(Fields.USERNAME));
        assertEquals(STEVE_OFFLINE.toString(), attributes.get(Fields.CLIENT_UUID));
        assertEquals("offline", attributes.get(Fields.CLIENT_UUID_KIND));
    }

    @Test
    void admittedPlayerIsCountedOnceWithoutAFurtherLoginRecord(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);

        env.createPlayer(env.createFlatInstance(), Pos.ZERO);

        assertEquals(1L, fixture.counter("lanius.logins"), "an admitted login is counted once");
        assertTrue(fixture.records("login").isEmpty(),
                "admission writes no login record; the attempt is recorded when its LoginStart arrives");
    }

    @Test
    void refusedAttemptsPutNoIdentityIntoMetricAttributes(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeConnection foreign = new FakeConnection("198.51.100.9");
        FakeConnection empty = new FakeConnection("198.51.100.8");

        Frames.feed(env.process(), foreign,
                Frames.handshake(FOREIGN, "example.org", 25565, LOGIN_INTENT),
                Frames.loginStart("Steve", STEVE_OFFLINE));
        env.process().packetListener().processClientPacket(
                new ClientHandshakePacket(CURRENT, "example.org", 25565, Intent.LOGIN), empty);
        env.process().packetListener().processClientPacket(new ClientLoginStartPacket("", STEVE_OFFLINE), empty);

        for (MetricData metric : fixture.metrics.collectAllMetrics()) {
            metric.getData().getPoints().forEach(point -> {
                assertNull(point.getAttributes().get(Fields.USERNAME), "username in metric " + metric.getName());
                assertNull(point.getAttributes().get(Fields.CLIENT_UUID), "client uuid in metric " + metric.getName());
                assertNull(point.getAttributes().get(Fields.CLIENT_UUID_KIND), "uuid kind in metric " + metric.getName());
            });
        }
        assertEquals(0L, fixture.counter("lanius.logins"), "refused attempts must not count as logins");
    }

    private static String kickText(FakeConnection client) {
        return HoneypotProtocolTest.kickText(client);
    }
}
