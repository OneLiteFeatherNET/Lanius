package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import net.minestom.server.network.player.PlayerConnection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One accepted connection. Every record carries its identifier, is stamped in emission order, and the
 * session writes exactly one disconnect record.
 */
final class Session {

    private final UUID id;
    private final PlayerConnection connection;
    private final Clock clock;
    private final EventLog log;
    private final Instant acceptedAt;

    private Instant lastRecordedAt;
    private Instant lastInputAt;
    private boolean admitted;
    private boolean closed;

    Session(UUID id, PlayerConnection connection, Clock clock, EventLog log) {
        this.id = id;
        this.connection = connection;
        this.clock = clock;
        this.log = log;
        this.acceptedAt = clock.instant();
        this.lastInputAt = acceptedAt;
    }

    UUID id() {
        return id;
    }

    PlayerConnection connection() {
        return connection;
    }

    synchronized Instant lastInputAt() {
        return lastInputAt;
    }

    synchronized void touch(Instant at) {
        lastInputAt = at;
    }

    synchronized boolean admitted() {
        return admitted;
    }

    synchronized void markAdmitted() {
        admitted = true;
    }

    /** Clears the admission flag and returns whether it was set. */
    synchronized boolean endAdmission() {
        boolean was = admitted;
        admitted = false;
        return was;
    }

    /** Writes one record of this session. Ignored once the session is closed. */
    synchronized void record(String event, Attributes fields) {
        if (closed) {
            return;
        }
        write(event, fields);
    }

    /** Writes the single disconnect record, with the time since the connection was accepted. */
    synchronized void close() {
        if (closed) {
            return;
        }
        long durationMs = Duration.between(acceptedAt, clock.instant()).toMillis();
        write("disconnect", Attributes.builder().put(Fields.DURATION_MS, durationMs).build());
        closed = true;
    }

    synchronized boolean isClosed() {
        return closed;
    }

    private void write(String event, Attributes fields) {
        AttributesBuilder builder = Fields.event(event).put(Fields.SESSION_ID, id.toString());
        builder.putAll(fields);
        Instant now = clock.instant();
        if (lastRecordedAt != null && now.isBefore(lastRecordedAt)) {
            now = lastRecordedAt;
        }
        lastRecordedAt = now;
        log.write(now, builder.build());
    }
}
