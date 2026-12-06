package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import net.onelitefeather.lanius.traffic.ByteTally;
import net.onelitefeather.lanius.traffic.FakeSelectorProvider;
import net.onelitefeather.lanius.traffic.FakeSocketChannel;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionsTest {

    private static final Instant START = Instant.parse("2026-12-05T10:00:00Z");

    private final InMemoryLogRecordExporter exporter = InMemoryLogRecordExporter.create();
    private final EventLog log = new EventLog(OpenTelemetrySdk.builder()
            .setLoggerProvider(SdkLoggerProvider.builder()
                    .addLogRecordProcessor(SimpleLogRecordProcessor.create(exporter))
                    .build())
            .build()
            .getSdkLoggerProvider()
            .get("net.onelitefeather.lanius"));
    private final MutableClock clock = new MutableClock(START);
    private final BytesProbe bytes = new BytesProbe();
    private final Deque<UUID> ids = new ArrayDeque<>(List.of(
            UUID.fromString("00000000-0000-4000-8000-000000000001"),
            UUID.fromString("00000000-0000-4000-8000-000000000002"),
            UUID.fromString("00000000-0000-4000-8000-000000000003")));

    @Test
    void acceptCreatesASessionWithTheSuppliedIdentifierAndAcceptInstant() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        Runnable closed = sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), new ByteTally());

        clock.advance(Duration.ofMillis(1_500));
        closed.run();

        Attributes record = onlyDisconnect();
        assertEquals("00000000-0000-4000-8000-000000000001", record.get(Fields.SESSION_ID),
                "the session takes its identifier from the injected supplier");
        assertEquals(1_500L, record.get(Fields.DURATION_MS), "the duration runs from the accept instant of the injected clock");
    }

    @Test
    void acceptRecordsTheSocketsAddressAsClientAddress() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        Runnable closed = sessions.accepted(socket("198.51.100.9"), address("198.51.100.9"), new ByteTally());

        closed.run();

        assertEquals("198.51.100.9", onlyDisconnect().get(Fields.CLIENT_ADDRESS),
                "client.address must be the source address of the accepted socket");
    }

    @Test
    void twoAcceptsGetDifferentIdentifiers() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        Runnable first = sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), new ByteTally());
        Runnable second = sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), new ByteTally());

        first.run();
        second.run();

        List<LogRecordData> records = exporter.getFinishedLogRecordItems();
        assertFalse(records.get(0).getAttributes().get(Fields.SESSION_ID)
                .equals(records.get(1).getAttributes().get(Fields.SESSION_ID)), "two connections must not share a session");
    }

    @Test
    void neverHandshakingConnectionGetsOneDisconnectRecordWithItsBytes() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        ByteTally tally = new ByteTally();
        Runnable closed = sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), tally);
        tally.addInbound(4_096);

        closed.run();

        Attributes record = onlyDisconnect();
        assertEquals(4_096L, record.get(Fields.BYTES_IN), "bytes of a connection that never handshakes must be recorded");
        assertEquals("198.51.100.1", record.get(Fields.CLIENT_ADDRESS));
        assertEquals(4_096L, bytes.exported("in"), "and counted");
    }

    @Test
    void closingAnAcceptedSessionTwiceWritesOneRecord() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        Runnable closed = sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), new ByteTally());

        closed.run();
        closed.run();

        assertEquals(1, exporter.getFinishedLogRecordItems().size());
    }

    @Test
    void sameConnectionKeepsItsSession() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        FakeConnection connection = new FakeConnection("198.51.100.1");

        assertTrue(sessions.forConnection(connection) == sessions.forConnection(connection));
    }

    @Test
    void admissionStopsAtThePlayerCap() {
        Sessions sessions = sessions(1, Duration.ofSeconds(60));
        Session first = sessions.forConnection(new FakeConnection("198.51.100.1"));
        Session second = sessions.forConnection(new FakeConnection("198.51.100.2"));

        assertTrue(sessions.admit(first));
        assertFalse(sessions.admit(second));
    }

    @Test
    void closingAnAdmittedSessionFreesItsSlot() {
        Sessions sessions = sessions(1, Duration.ofSeconds(60));
        Session first = sessions.forConnection(new FakeConnection("198.51.100.1"));
        sessions.admit(first);

        sessions.close(first);

        assertTrue(sessions.admit(sessions.forConnection(new FakeConnection("198.51.100.2"))));
    }

    @Test
    void idleAdmittedPlayerIsKickedAfterTheIdleTimeout() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        FakeConnection connection = new FakeConnection("198.51.100.1");
        Session session = sessions.forConnection(connection);
        sessions.admit(session);

        clock.advance(Duration.ofSeconds(59));
        sessions.sweep();
        assertTrue(connection.isOnline(), "player must still be online before the timeout");

        clock.advance(Duration.ofSeconds(1));
        sessions.sweep();

        assertFalse(connection.isOnline());
        LogRecordData disconnect = exporter.getFinishedLogRecordItems().get(0);
        assertEquals("disconnect", disconnect.getAttributes().get(Fields.EVENT));
        assertEquals(60_000L, disconnect.getAttributes().get(Fields.DURATION_MS));
    }

    @Test
    void touchingASessionPostponesTheIdleKick() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        FakeConnection connection = new FakeConnection("198.51.100.1");
        Session session = sessions.forConnection(connection);
        sessions.admit(session);

        clock.advance(Duration.ofSeconds(50));
        sessions.touch(session);
        clock.advance(Duration.ofSeconds(50));
        sessions.sweep();

        assertTrue(connection.isOnline());
    }

    @Test
    void connectionThatClosedItselfGetsExactlyOneDisconnectRecord() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        FakeConnection connection = new FakeConnection("198.51.100.1");
        sessions.forConnection(connection);

        clock.advance(Duration.ofSeconds(2));
        connection.disconnect();
        sessions.sweep();
        sessions.sweep();

        assertEquals(1, exporter.getFinishedLogRecordItems().size());
    }

    @Test
    void exportBytesCountsEveryOpenSessionOnce() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        ByteTally first = new ByteTally();
        ByteTally second = new ByteTally();
        sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), first);
        sessions.accepted(socket("198.51.100.2"), address("198.51.100.2"), second);
        first.addInbound(10);
        second.addInbound(20);

        sessions.exportBytes();
        sessions.exportBytes();

        assertEquals(30L, bytes.exported("in"), "each open session contributes its bytes once, however often it is exported");
    }

    @Test
    void closeAllWritesOneRecordPerOpenSession() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        sessions.accepted(socket("198.51.100.1"), address("198.51.100.1"), new ByteTally());
        sessions.accepted(socket("198.51.100.2"), address("198.51.100.2"), new ByteTally());

        sessions.closeAll();

        assertEquals(2, exporter.getFinishedLogRecordItems().size(), "shutdown must end every session with its record");
    }

    @Test
    void silentSocketIsClosedByTheIdleTimeoutWithOneRecordWithItsBytes() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        FakeSocketChannel socket = socket("198.51.100.1");
        ByteTally tally = new ByteTally();
        sessions.accepted(socket, address("198.51.100.1"), tally);
        tally.addInbound(4_096);

        clock.advance(Duration.ofSeconds(59));
        sessions.sweep();
        assertTrue(socket.isOpen(), "a socket must stay open before the idle timeout");

        clock.advance(Duration.ofSeconds(1));
        sessions.sweep();
        sessions.sweep();

        assertFalse(socket.isOpen(), "a socket that never handshakes must be closed by the idle sweep");
        Attributes record = onlyDisconnect();
        assertEquals(4_096L, record.get(Fields.BYTES_IN), "the record must carry the bytes received before the silence");
        assertEquals("198.51.100.1", record.get(Fields.CLIENT_ADDRESS));
    }

    @Test
    void acceptFromAnInternalAddressWritesNoDisconnectRecord() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        Runnable closed = sessions.accepted(socket("10.0.0.5"), address("10.0.0.5"), new ByteTally());

        closed.run();

        assertEquals(0, exporter.getFinishedLogRecordItems().size(),
                "a connection from a private address must not produce a disconnect record");
    }

    @Test
    void acceptFromAPublicAddressWritesADisconnectRecord() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        Runnable closed = sessions.accepted(socket("203.0.113.7"), address("203.0.113.7"), new ByteTally());

        closed.run();

        assertEquals("203.0.113.7", onlyDisconnect().get(Fields.CLIENT_ADDRESS));
    }

    @Test
    void internalConnectionCountsNoBytes() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        ByteTally tally = new ByteTally();
        Runnable closed = sessions.accepted(socket("10.0.0.5"), address("10.0.0.5"), tally);
        tally.addInbound(4_096);

        sessions.exportBytes();
        closed.run();

        assertEquals(0L, bytes.exported("in"), "bytes of an internal connection must not reach the byte counter");
    }

    @Test
    void internalConnectionTakesNoPlayerSlot() {
        Sessions sessions = sessions(1, Duration.ofSeconds(60));
        Session internal = sessions.forConnection(new FakeConnection("10.0.0.5"));
        Session public1 = sessions.forConnection(new FakeConnection("203.0.113.7"));

        assertTrue(sessions.admit(internal));
        assertTrue(sessions.admit(public1), "an internal connection must not use up the player cap");
    }

    @Test
    void silentInternalConnectionIsStillKickedByTheIdleTimeoutWithoutRecord() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));
        FakeConnection connection = new FakeConnection("10.0.0.5");
        sessions.forConnection(connection);

        clock.advance(Duration.ofSeconds(60));
        sessions.sweep();

        assertFalse(connection.isOnline(), "an idle internal connection must still be ended, or it would hang");
        assertEquals(0, exporter.getFinishedLogRecordItems().size());
    }

    private Attributes onlyDisconnect() {
        List<LogRecordData> records = exporter.getFinishedLogRecordItems();
        assertEquals(1, records.size(), "exactly one record must be written for the session");
        assertEquals("disconnect", records.get(0).getAttributes().get(Fields.EVENT));
        return records.get(0).getAttributes();
    }

    private static FakeSocketChannel socket(String ip) {
        return new FakeSocketChannel(new FakeSelectorProvider(), address(ip));
    }

    private static InetSocketAddress address(String ip) {
        return new InetSocketAddress(ip, 40_000);
    }

    private Sessions sessions(int cap, Duration idle) {
        return new Sessions(clock, ids::pop, log, bytes.telemetry, idle, cap);
    }
}
