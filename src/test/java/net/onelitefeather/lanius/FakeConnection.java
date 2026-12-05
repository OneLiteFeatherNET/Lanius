package net.onelitefeather.lanius;

import net.minestom.server.network.NetworkBuffer;
import net.minestom.server.network.packet.server.SendablePacket;
import net.minestom.server.network.player.PlayerConnection;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.List;

/** In-memory connection: records what the server sends and never touches a socket. */
final class FakeConnection extends PlayerConnection {

    private final SocketAddress address;
    private final List<SendablePacket> sent = new ArrayList<>();
    private volatile boolean online = true;

    FakeConnection(String ip) {
        this.address = new InetSocketAddress(ip, 40_000);
    }

    @Override
    public void sendPacket(SendablePacket packet) {
        synchronized (sent) {
            sent.add(packet);
        }
    }

    @Override
    public SocketAddress getRemoteAddress() {
        return address;
    }

    @Override
    public void disconnect() {
        online = false;
    }

    @Override
    public boolean isOnline() {
        return online;
    }

    List<SendablePacket> sent() {
        synchronized (sent) {
            return List.copyOf(sent);
        }
    }
}
