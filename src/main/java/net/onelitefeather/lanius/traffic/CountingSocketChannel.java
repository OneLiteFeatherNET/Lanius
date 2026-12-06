package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.SelectorProvider;
import java.util.Set;

/** An accepted socket that adds the bytes of every read and write to its {@link ByteTally}. Nothing is changed. */
final class CountingSocketChannel extends SocketChannel {

    private final SelectorProvider owner;
    private final SocketChannel delegate;
    private final ByteTally tally;
    private volatile Runnable onClose = () -> {
    };

    CountingSocketChannel(SelectorProvider owner, SocketChannel delegate, ByteTally tally) {
        super(owner);
        this.owner = owner;
        this.delegate = delegate;
        this.tally = tally;
    }

    /** Set once, by the accepting channel, before the caller sees this channel. */
    void onClose(Runnable action) {
        this.onClose = action;
    }

    @Override
    public int read(ByteBuffer dst) throws IOException {
        int count = delegate.read(dst);
        tally.addInbound(count);
        return count;
    }

    @Override
    public long read(ByteBuffer[] dsts, int offset, int length) throws IOException {
        long count = delegate.read(dsts, offset, length);
        tally.addInbound(count);
        return count;
    }

    @Override
    public int write(ByteBuffer src) throws IOException {
        int count = delegate.write(src);
        tally.addOutbound(count);
        return count;
    }

    @Override
    public long write(ByteBuffer[] srcs, int offset, int length) throws IOException {
        long count = delegate.write(srcs, offset, length);
        tally.addOutbound(count);
        return count;
    }

    @Override
    public SocketAddress getRemoteAddress() throws IOException {
        return delegate.getRemoteAddress();
    }

    @Override
    public SocketAddress getLocalAddress() throws IOException {
        return delegate.getLocalAddress();
    }

    @Override
    public SocketChannel bind(SocketAddress local) throws IOException {
        delegate.bind(local);
        return this;
    }

    @Override
    public <T> SocketChannel setOption(SocketOption<T> name, T value) throws IOException {
        delegate.setOption(name, value);
        return this;
    }

    @Override
    public <T> T getOption(SocketOption<T> name) throws IOException {
        return delegate.getOption(name);
    }

    @Override
    public Set<SocketOption<?>> supportedOptions() {
        return delegate.supportedOptions();
    }

    @Override
    public SocketChannel shutdownInput() throws IOException {
        delegate.shutdownInput();
        return this;
    }

    @Override
    public SocketChannel shutdownOutput() throws IOException {
        delegate.shutdownOutput();
        return this;
    }

    @Override
    public java.net.Socket socket() {
        return delegate.socket();
    }

    @Override
    public boolean isConnected() {
        return delegate.isConnected();
    }

    @Override
    public boolean isConnectionPending() {
        return delegate.isConnectionPending();
    }

    @Override
    public boolean connect(SocketAddress remote) throws IOException {
        return delegate.connect(remote);
    }

    @Override
    public boolean finishConnect() throws IOException {
        return delegate.finishConnect();
    }

    @Override
    protected void implCloseSelectableChannel() throws IOException {
        try {
            delegate.close();
        } finally {
            onClose.run();
        }
    }

    @Override
    protected void implConfigureBlocking(boolean block) throws IOException {
        delegate.configureBlocking(block);
    }
}
