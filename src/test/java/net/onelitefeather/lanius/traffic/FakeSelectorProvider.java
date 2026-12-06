package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.net.ProtocolFamily;
import java.nio.channels.DatagramChannel;
import java.nio.channels.Pipe;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.AbstractSelector;
import java.nio.channels.spi.SelectorProvider;

/**
 * Stands in for the platform provider. It hands out fake channels and records which non-socket operations were
 * asked; the non-socket results are null because the tests need only the call, not an object.
 */
public final class FakeSelectorProvider extends SelectorProvider {

    public final FakeServerSocketChannel server = new FakeServerSocketChannel(this);
    public final FakeSocketChannel client = new FakeSocketChannel(this, null);
    public int datagramCalls;
    public int pipeCalls;
    public int selectorCalls;
    public int serverCalls;
    public int socketCalls;

    @Override
    public DatagramChannel openDatagramChannel() {
        datagramCalls++;
        return null;
    }

    @Override
    public DatagramChannel openDatagramChannel(ProtocolFamily family) {
        datagramCalls++;
        return null;
    }

    @Override
    public Pipe openPipe() {
        pipeCalls++;
        return null;
    }

    @Override
    public AbstractSelector openSelector() {
        selectorCalls++;
        return null;
    }

    @Override
    public ServerSocketChannel openServerSocketChannel() {
        serverCalls++;
        return server;
    }

    @Override
    public ServerSocketChannel openServerSocketChannel(ProtocolFamily family) {
        serverCalls++;
        return server;
    }

    @Override
    public SocketChannel openSocketChannel() throws IOException {
        socketCalls++;
        return client;
    }

    @Override
    public SocketChannel openSocketChannel(ProtocolFamily family) throws IOException {
        socketCalls++;
        return client;
    }
}
