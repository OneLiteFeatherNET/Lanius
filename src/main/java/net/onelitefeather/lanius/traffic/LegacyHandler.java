package net.onelitefeather.lanius.traffic;

import java.net.SocketAddress;
import java.nio.channels.SocketChannel;

/** Answers a legacy server list ping that arrived as the first read of an accepted socket. */
@FunctionalInterface
public interface LegacyHandler {

    /**
     * Called once per legacy request, on the thread that reads the socket.
     *
     * @return the bytes to write back; an empty array writes nothing, and the connection ends either way
     */
    byte[] answer(LegacyRecognition.Kind kind, SocketChannel channel, SocketAddress remote);
}
