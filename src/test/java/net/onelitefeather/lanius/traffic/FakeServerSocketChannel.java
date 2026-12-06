package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.SelectorProvider;

/** A scripted server socket: {@code next} is what the next {@code accept()} returns, and no socket is opened. */
public final class FakeServerSocketChannel extends ServerSocketChannel {

    public SocketChannel next;

    public FakeServerSocketChannel(SelectorProvider provider) {
        super(provider);
    }

    @Override
    public SocketChannel accept() {
        return next;
    }

    @Override
    public ServerSocketChannel bind(SocketAddress local, int backlog) {
        return this;
    }

    @Override
    public <T> ServerSocketChannel setOption(SocketOption<T> name, T value) {
        return this;
    }

    @Override
    public <T> T getOption(SocketOption<T> name) {
        return null;
    }

    @Override
    public java.util.Set<SocketOption<?>> supportedOptions() {
        return java.util.Set.of();
    }

    @Override
    public ServerSocket socket() {
        throw new UnsupportedOperationException("not used by the counting tests");
    }

    @Override
    public SocketAddress getLocalAddress() {
        return null;
    }

    @Override
    protected void implCloseSelectableChannel() throws IOException {
        // Nothing to release: the fake holds no descriptor.
    }

    @Override
    protected void implConfigureBlocking(boolean block) throws IOException {
        // Blocking mode is not observable on the fake.
    }
}
