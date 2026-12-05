package net.onelitefeather.lanius;

import net.kyori.adventure.text.Component;
import net.minestom.server.network.player.PlayerConnection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Open sessions, the player cap and the idle sweep. All time comes from the injected clock. */
final class Sessions {

    static final Component IDLE_TIMEOUT = Component.text("Idle timeout");

    private final Clock clock;
    private final Supplier<UUID> ids;
    private final EventLog log;
    private final Duration idleTimeout;
    private final int playerCap;
    private final Map<PlayerConnection, Session> byConnection = new ConcurrentHashMap<>();
    private final Object admissionLock = new Object();
    private int admittedCount;

    Sessions(Clock clock, Supplier<UUID> ids, EventLog log, Duration idleTimeout, int playerCap) {
        this.clock = clock;
        this.ids = ids;
        this.log = log;
        this.idleTimeout = idleTimeout;
        this.playerCap = playerCap;
    }

    Session forConnection(PlayerConnection connection) {
        return byConnection.computeIfAbsent(connection, c -> new Session(ids.get(), c, clock, log));
    }

    void touch(Session session) {
        session.touch(clock.instant());
    }

    /** Admits the session if the cap has room. Returns true when it is admitted (now or before). */
    boolean admit(Session session) {
        synchronized (admissionLock) {
            if (session.admitted()) {
                return true;
            }
            if (admittedCount >= playerCap) {
                return false;
            }
            session.markAdmitted();
            admittedCount++;
            return true;
        }
    }

    int admittedCount() {
        synchronized (admissionLock) {
            return admittedCount;
        }
    }

    /** Ends the session: releases its admission, writes its disconnect record and forgets it. */
    void close(Session session) {
        synchronized (admissionLock) {
            if (session.endAdmission()) {
                admittedCount--;
            }
        }
        session.close();
        byConnection.remove(session.connection(), session);
    }

    /** Called once per server tick. Ends sessions whose connection is gone and kicks the ones that went silent. */
    void sweep() {
        Instant now = clock.instant();
        for (Session session : List.copyOf(byConnection.values())) {
            if (!session.connection().isOnline()) {
                close(session);
            } else if (Duration.between(session.lastInputAt(), now).compareTo(idleTimeout) >= 0) {
                session.connection().kick(IDLE_TIMEOUT);
                close(session);
            }
        }
    }

    void closeAll() {
        for (Session session : List.copyOf(byConnection.values())) {
            close(session);
        }
    }
}
