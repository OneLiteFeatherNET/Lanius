package net.onelitefeather.lanius;

import net.kyori.adventure.text.Component;
import net.minestom.server.network.player.PlayerConnection;
import net.minestom.server.network.player.PlayerSocketConnection;
import net.onelitefeather.lanius.traffic.AcceptObserver;
import net.onelitefeather.lanius.traffic.ByteTally;
import net.onelitefeather.lanius.traffic.LegacyHandler;
import net.onelitefeather.lanius.traffic.SelfCheck;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.channels.Channel;
import java.nio.channels.SocketChannel;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Open sessions, the player cap and the idle sweep. A session starts when its socket is accepted, so every
 * accepted connection has one, and a handshake attaches its connection to it. All time comes from the injected clock.
 */
final class Sessions implements AcceptObserver {

    static final Component IDLE_TIMEOUT = Component.text("Idle timeout");

    private final Clock clock;
    private final Supplier<UUID> ids;
    private final EventLog log;
    private final Telemetry telemetry;
    private final Duration idleTimeout;
    private final int playerCap;
    private final Predicate<SocketAddress> publicSource;
    private final LegacyHandler legacy;
    private final Map<Object, Session> byKey = new ConcurrentHashMap<>();
    private final Object admissionLock = new Object();
    private int admittedCount;

    Sessions(Clock clock, Supplier<UUID> ids, EventLog log, Telemetry telemetry, Duration idleTimeout, int playerCap) {
        this(clock, ids, log, telemetry, idleTimeout, playerCap, SourceAddress::isPublic, null);
    }

    /** @param publicSource decides which source addresses are recorded; the server uses {@link SourceAddress#isPublic} */
    Sessions(Clock clock, Supplier<UUID> ids, EventLog log, Telemetry telemetry, Duration idleTimeout, int playerCap,
             Predicate<SocketAddress> publicSource) {
        this(clock, ids, log, telemetry, idleTimeout, playerCap, publicSource, null);
    }

    /** @param legacy answers the legacy server list pings of the accepted sockets; null answers none */
    Sessions(Clock clock, Supplier<UUID> ids, EventLog log, Telemetry telemetry, Duration idleTimeout, int playerCap,
             Predicate<SocketAddress> publicSource, LegacyHandler legacy) {
        this.legacy = legacy;
        this.clock = clock;
        this.ids = ids;
        this.log = log;
        this.telemetry = telemetry;
        this.idleTimeout = idleTimeout;
        this.playerCap = playerCap;
        this.publicSource = publicSource;
    }

    /** Called on the accept thread: creates the session of the socket, before any read of it. */
    @Override
    public Runnable accepted(SocketChannel channel, SocketAddress remote, ByteTally tally) {
        Session session = create(channel, remote, tally);
        byKey.put(channel, session);
        return () -> close(session);
    }

    @Override
    public LegacyHandler legacy() {
        return legacy;
    }

    /** The session of a socket that is read before any connection exists, such as a legacy ping. */
    Session forChannel(SocketChannel channel, SocketAddress remote) {
        return byKey.computeIfAbsent(channel, k -> create(k, remote, new ByteTally()));
    }

    /**
     * The session of a connection. Connections of accepted sockets find the session created at accept; any other
     * connection gets one now, with no byte counting.
     */
    Session forConnection(PlayerConnection connection) {
        Object key = keyOf(connection);
        Session session = byKey.computeIfAbsent(key, k -> create(k, connection.getRemoteAddress(), new ByteTally()));
        if (session.connection() == null) {
            session.attach(connection);
        }
        return session;
    }

    void touch(Session session) {
        session.touch(clock.instant());
    }

    /**
     * Admits the session if the cap has room. Returns true when it is admitted (now or before). A silent session
     * is served regardless of the cap and takes no slot, so it is never released.
     */
    boolean admit(Session session) {
        if (session.silent()) {
            return true;
        }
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
        byKey.remove(session.key(), session);
    }

    /**
     * Called once per server tick. Ends sessions whose connection is gone and kicks the ones that went silent.
     * A socket that never handshakes is silent from its accept on: it is closed by the same idle timeout.
     */
    void sweep() {
        Instant now = clock.instant();
        for (Session session : List.copyOf(byKey.values())) {
            PlayerConnection connection = session.connection();
            if (connection == null) {
                if (idle(session, now)) {
                    closeSocket(session);
                    close(session);
                }
                continue;
            }
            if (!connection.isOnline()) {
                close(session);
            } else if (idle(session, now)) {
                connection.kick(IDLE_TIMEOUT);
                close(session);
            }
        }
    }

    private boolean idle(Session session, Instant now) {
        return Duration.between(session.lastInputAt(), now).compareTo(idleTimeout) >= 0;
    }

    /**
     * Closes the accepted socket of a session. Closing the counting channel ends the session through its close
     * action; the explicit close that follows is then a no-op. A failing close still leaves the session to be ended.
     */
    private static void closeSocket(Session session) {
        if (session.key() instanceof Channel socket) {
            try {
                socket.close();
            } catch (IOException e) {
                // The socket is being dropped anyway; the session is ended by the caller.
            }
        }
    }

    /** Called on the scheduler every 200 ticks: exports the bytes of every open session since its last export. */
    void exportBytes() {
        for (Session session : List.copyOf(byKey.values())) {
            session.exportBytes();
        }
    }

    void closeAll() {
        for (Session session : List.copyOf(byKey.values())) {
            close(session);
        }
    }

    /**
     * The one place a session is made. The self-check's own connection and any connection from an internal source
     * are silent: they are served and swept like the others, but write, count and admit nothing.
     */
    private Session create(Object key, SocketAddress remote, ByteTally tally) {
        boolean probe = SelfCheck.claims(remote, tally);
        boolean silent = probe || !publicSource.test(remote);
        return new Session(ids.get(), key, addressOf(remote), tally, silent, clock, log, telemetry);
    }

    private static Object keyOf(PlayerConnection connection) {
        if (connection instanceof PlayerSocketConnection socket && socket.getChannel() != null) {
            return socket.getChannel();
        }
        return connection;
    }

    static String addressOf(SocketAddress remote) {
        if (remote instanceof InetSocketAddress inet && inet.getAddress() != null) {
            return inet.getAddress().getHostAddress();
        }
        return "unknown";
    }
}
