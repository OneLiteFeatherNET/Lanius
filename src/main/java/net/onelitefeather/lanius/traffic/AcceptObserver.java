package net.onelitefeather.lanius.traffic;

import java.net.SocketAddress;
import java.nio.channels.SocketChannel;

/** Receives every socket the server accepts, before its first read. */
public interface AcceptObserver {

    /** Observes nothing: the counts go nowhere, which the startup self-check reports as a failure. */
    AcceptObserver NONE = (channel, remote, tally) -> () -> {
    };

    /**
     * Called on the accepting thread for each accepted socket.
     *
     * @param channel the counting channel the server will use for the connection
     * @param remote  the source address of the socket
     * @param tally   the byte totals of the socket, updated by every transfer on it
     * @return the action to run once the socket is closed, run exactly once
     */
    Runnable accepted(SocketChannel channel, SocketAddress remote, ByteTally tally);

    /** Answers the legacy server list pings of the sockets observed here; null, the default, answers none. */
    default LegacyHandler legacy() {
        return null;
    }
}
