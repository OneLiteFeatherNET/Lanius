package net.onelitefeather.lanius;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import net.minestom.server.network.player.PlayerConnection;
import net.onelitefeather.lanius.traffic.ByteTally;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One accepted connection. Every record carries its identifier, is stamped in emission order, and the
 * session writes exactly one disconnect record. The byte totals of the socket are exported as the session runs
 * and at close; the disconnect record carries exactly what was exported.
 */
final class Session {

    private final UUID id;
    private final Object key;
    private final String clientAddress;
    private final ByteTally tally;
    private final boolean silent;
    private final Clock clock;
    private final EventLog log;
    private final Telemetry telemetry;
    private final Instant acceptedAt;

    private PlayerConnection connection;
    private Instant lastRecordedAt;
    private Instant lastInputAt;
    private boolean admitted;
    private boolean closed;
    private long exportedInbound;
    private long exportedOutbound;

    /**
     * @param key     the object the registry finds the session by: the accepted channel, or the connection
     * @param silent  whether the connection is the startup self-check's own or comes from an internal address;
     *                such a session writes no record, counts no bytes and takes no player slot
     */
    Session(UUID id, Object key, String clientAddress, ByteTally tally, boolean silent,
            Clock clock, EventLog log, Telemetry telemetry) {
        this.id = id;
        this.key = key;
        this.clientAddress = clientAddress;
        this.tally = tally;
        this.silent = silent;
        this.clock = clock;
        this.log = log;
        this.telemetry = telemetry;
        this.acceptedAt = clock.instant();
        this.lastInputAt = acceptedAt;
    }

    UUID id() {
        return id;
    }

    Object key() {
        return key;
    }

    boolean silent() {
        return silent;
    }

    /** The connection of the session, or {@code null} until its handshake attached one. */
    synchronized PlayerConnection connection() {
        return connection;
    }

    synchronized void attach(PlayerConnection connection) {
        this.connection = connection;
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
        if (closed || silent) {
            return;
        }
        write(event, fields);
    }

    /** Exports the bytes counted since the previous export to the counter. Called on the scheduler, every 200 ticks. */
    synchronized void exportBytes() {
        if (closed || silent) {
            return;
        }
        exportDelta();
    }

    /** Exports the remaining bytes, then writes the single disconnect record with the session totals. */
    synchronized void close() {
        if (closed) {
            return;
        }
        if (!silent) {
            exportDelta();
            long durationMs = Duration.between(acceptedAt, clock.instant()).toMillis();
            write("disconnect", Attributes.builder()
                    .put(Fields.DURATION_MS, durationMs)
                    .put(Fields.BYTES_IN, exportedInbound)
                    .put(Fields.BYTES_OUT, exportedOutbound)
                    .put(Fields.CLIENT_ADDRESS, clientAddress)
                    .build());
        }
        closed = true;
    }

    synchronized boolean isClosed() {
        return closed;
    }

    private void exportDelta() {
        ByteTally.Delta delta = tally.takeDelta();
        exportedInbound += delta.inbound();
        exportedOutbound += delta.outbound();
        telemetry.bytes(delta.inbound(), delta.outbound());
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
