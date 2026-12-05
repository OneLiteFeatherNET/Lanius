package net.onelitefeather.lanius;

import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import org.junit.jupiter.api.Test;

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
    private final Deque<UUID> ids = new ArrayDeque<>(List.of(
            UUID.fromString("00000000-0000-4000-8000-000000000001"),
            UUID.fromString("00000000-0000-4000-8000-000000000002"),
            UUID.fromString("00000000-0000-4000-8000-000000000003")));

    @Test
    void twoConnectionsGetDifferentIdentifiers() {
        Sessions sessions = sessions(20, Duration.ofSeconds(60));

        Session first = sessions.forConnection(new FakeConnection("198.51.100.1"));
        Session second = sessions.forConnection(new FakeConnection("198.51.100.1"));

        assertFalse(first.id().equals(second.id()));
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

    private Sessions sessions(int cap, Duration idle) {
        return new Sessions(clock, ids::pop, log, idle, cap);
    }
}
