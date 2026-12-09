package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import net.minestom.server.network.player.PlayerSocketConnection;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.onelitefeather.lanius.traffic.ByteTally;
import net.onelitefeather.lanius.traffic.FakeSelectorProvider;
import net.onelitefeather.lanius.traffic.FakeSocketChannel;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Byte export and the attachment of connections, driven by Env ticks; sockets are fakes, nothing is opened. */
@EnvTest
class HoneypotTrafficTest {

    private static final SocketAddress REMOTE = new InetSocketAddress("198.51.100.7", 40_000);

    @Test
    void bytesOfAnOpenSessionAreExportedByTheTwoHundredTickFlush(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        ByteTally tally = new ByteTally();
        fixture.honeypot.accepts().accepted(socket(), REMOTE, tally);
        tally.addInbound(100);

        tick(env, 200);

        assertEquals(100L, fixture.counter("lanius.bytes", "direction", "in"),
                "the bytes of an open session must be in the counter after 200 ticks, without waiting for its close");
    }

    @Test
    void aLaterFlushAddsOnlyTheBytesSincePreviousFlush(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        ByteTally tally = new ByteTally();
        fixture.honeypot.accepts().accepted(socket(), REMOTE, tally);
        tally.addInbound(100);
        tick(env, 200);

        tally.addInbound(40);
        tick(env, 200);

        assertEquals(140L, fixture.counter("lanius.bytes", "direction", "in"),
                "the second flush must not count the 100 bytes of the first");
    }

    @Test
    void theConnectionOfASocketAttachesToTheSessionCreatedAtItsAccept(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeSocketChannel channel = socket();
        Runnable closed = fixture.honeypot.accepts().accepted(channel, REMOTE, new ByteTally());
        PlayerSocketConnection connection = connection(channel);

        Session session = fixture.honeypot.accepts().forConnection(connection);
        closed.run();

        Attributes disconnect = fixture.records("disconnect").get(0).getAttributes();
        assertEquals(session.id().toString(), disconnect.get(Fields.SESSION_ID),
                "the handshake must attach to the session of the same channel, not start a new one");
        assertEquals(connection, session.connection(), "the session must hold the connection the handshake created");
    }

    @Test
    void aClientThatLeavesRecordsItsTotalsAndTheAddressOfTheSocket(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeSocketChannel channel = socket();
        ByteTally tally = new ByteTally();
        fixture.honeypot.accepts().accepted(channel, REMOTE, tally);
        PlayerSocketConnection connection = connection(channel);
        fixture.honeypot.accepts().forConnection(connection);
        tally.addInbound(5_210);
        tally.addOutbound(88_431);

        connection.disconnect();
        fixture.honeypot.accepts().sweep();

        Attributes disconnect = fixture.records("disconnect").get(0).getAttributes();
        assertEquals(5_210L, disconnect.get(Fields.BYTES_IN), "a client disconnect must record its inbound total");
        assertEquals(88_431L, disconnect.get(Fields.BYTES_OUT), "a client disconnect must record its outbound total");
        assertEquals("198.51.100.7", disconnect.get(Fields.CLIENT_ADDRESS));
    }

    @Test
    void anIdleKickRecordsItsTotalsAndTheAddressOfTheSocket(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeSocketChannel channel = socket();
        ByteTally tally = new ByteTally();
        fixture.honeypot.accepts().accepted(channel, REMOTE, tally);
        PlayerSocketConnection connection = connection(channel);
        Session session = fixture.honeypot.accepts().forConnection(connection);
        fixture.honeypot.accepts().admit(session);
        tally.addInbound(12);
        fixture.clock.advance(java.time.Duration.ofSeconds(61));

        fixture.honeypot.accepts().sweep();

        Attributes disconnect = fixture.records("disconnect").get(0).getAttributes();
        assertEquals(12L, disconnect.get(Fields.BYTES_IN), "an idle kick must record the bytes of the session");
        assertEquals("198.51.100.7", disconnect.get(Fields.CLIENT_ADDRESS));
    }

    @Test
    void silentConnectionIsClosedAndRecordedWhenTheIdleTimeoutPassesOnTheTicks(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeSocketChannel channel = socket();
        fixture.honeypot.accepts().accepted(channel, REMOTE, new ByteTally());

        fixture.clock.advance(java.time.Duration.ofSeconds(61));
        env.tick();

        assertFalse(channel.isOpen(), "a connection that sends nothing must be closed after the idle timeout");
        assertEquals(1, fixture.records("disconnect").size(), "exactly one disconnect record must be written");
        assertEquals("198.51.100.7", fixture.records("disconnect").get(0).getAttributes().get(Fields.CLIENT_ADDRESS));
    }

    @Test
    void statusOnlyConnectionRecordsItsPingAndResponseBytesAndTheHandshakeAddress(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env);
        FakeSocketChannel channel = socket();
        ByteTally tally = new ByteTally();
        fixture.honeypot.accepts().accepted(channel, REMOTE, tally);
        PlayerSocketConnection connection = connection(channel);
        fixture.honeypot.accepts().forConnection(connection);
        // Handshake, status request and ping inbound; status response and pong outbound. Simulated byte counts.
        tally.addInbound(24);
        tally.addOutbound(310);

        connection.disconnect();
        fixture.honeypot.accepts().sweep();

        Attributes disconnect = fixture.records("disconnect").get(0).getAttributes();
        assertEquals(24L, disconnect.get(Fields.BYTES_IN), "the ping bytes must be in the record");
        assertEquals(310L, disconnect.get(Fields.BYTES_OUT), "the status response bytes must be in the record");
        assertEquals("198.51.100.7", disconnect.get(Fields.CLIENT_ADDRESS), "the address must equal the handshake's");
    }

    @Test
    void aConnectionFromAnInternalAddressWritesNoRecordAndNoBytes(Env env) {
        HoneypotFixture fixture = new HoneypotFixture(env, LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")), GeoLookup.NONE, SourceAddress::isPublic);
        SocketAddress internal = new InetSocketAddress("10.0.0.5", 40_000);
        FakeSocketChannel channel = new FakeSocketChannel(new FakeSelectorProvider(), internal);
        ByteTally tally = new ByteTally();
        fixture.honeypot.accepts().accepted(channel, internal, tally);
        PlayerSocketConnection connection = new PlayerSocketConnection(channel, internal,
                Thread.ofVirtual().unstarted(() -> { }), Thread.ofVirtual().unstarted(() -> { }));
        fixture.honeypot.accepts().forConnection(connection);
        tally.addInbound(5_210);

        connection.disconnect();
        fixture.honeypot.accepts().sweep();
        tick(env, 200);

        assertEquals(0, fixture.records("disconnect").size(), "a probe from a private address must write no disconnect record");
        assertEquals(0L, fixture.counter("lanius.bytes"), "and its bytes must not reach the byte counter");
    }

    private static FakeSocketChannel socket() {
        return new FakeSocketChannel(new FakeSelectorProvider(), REMOTE);
    }

    private static PlayerSocketConnection connection(FakeSocketChannel channel) {
        return new PlayerSocketConnection(channel, REMOTE,
                Thread.ofVirtual().unstarted(() -> { }), Thread.ofVirtual().unstarted(() -> { }));
    }

    private static void tick(Env env, int ticks) {
        for (int i = 0; i < ticks; i++) {
            env.tick();
        }
    }
}
