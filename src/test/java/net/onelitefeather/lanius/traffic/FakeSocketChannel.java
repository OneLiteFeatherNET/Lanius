package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.SelectorProvider;
import java.util.Set;

/** A scripted socket channel: every transfer returns the count the test set, and no socket is opened. */
public final class FakeSocketChannel extends SocketChannel {

    private final SocketAddress remote;
    private final SocketAddress local;
    public int readResult;
    public long writeResult;

    public FakeSocketChannel(SelectorProvider provider, SocketAddress remote) {
        super(provider);
        this.remote = remote;
        this.local = null;
    }

    @Override
    public int read(ByteBuffer dst) {
        return readResult;
    }

    @Override
    public long read(ByteBuffer[] dsts, int offset, int length) {
        return readResult;
    }

    @Override
    public int write(ByteBuffer src) {
        return (int) writeResult;
    }

    @Override
    public long write(ByteBuffer[] srcs, int offset, int length) {
        return writeResult;
    }

    @Override
    public SocketAddress getRemoteAddress() {
        return remote;
    }

    @Override
    public SocketAddress getLocalAddress() {
        return local;
    }

    @Override
    public SocketChannel bind(SocketAddress local) {
        return this;
    }

    @Override
    public <T> SocketChannel setOption(SocketOption<T> name, T value) {
        return this;
    }

    @Override
    public <T> T getOption(SocketOption<T> name) {
        return null;
    }

    @Override
    public Set<SocketOption<?>> supportedOptions() {
        return Set.of();
    }

    @Override
    public SocketChannel shutdownInput() {
        return this;
    }

    @Override
    public SocketChannel shutdownOutput() {
        return this;
    }

    @Override
    public java.net.Socket socket() {
        throw new UnsupportedOperationException("not used by the counting tests");
    }

    @Override
    public boolean isConnected() {
        return true;
    }

    @Override
    public boolean isConnectionPending() {
        return false;
    }

    @Override
    public boolean connect(SocketAddress remote) {
        return true;
    }

    @Override
    public boolean finishConnect() {
        return true;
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
