package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.SelectorProvider;
import java.util.function.Supplier;

/** The server socket of the honeypot: every socket it accepts is wrapped in a {@link CountingSocketChannel}. */
final class CountingServerSocketChannel extends ServerSocketChannel {

    private final SelectorProvider owner;
    private final ServerSocketChannel delegate;
    private final Supplier<AcceptObserver> observers;

    CountingServerSocketChannel(SelectorProvider owner, ServerSocketChannel delegate, Supplier<AcceptObserver> observers) {
        super(owner);
        this.owner = owner;
        this.delegate = delegate;
        this.observers = observers;
    }

    @Override
    public SocketChannel accept() throws IOException {
        SocketChannel raw = delegate.accept();
        if (raw == null) {
            return null;
        }
        ByteTally tally = new ByteTally();
        CountingSocketChannel counting = new CountingSocketChannel(owner, raw, tally);
        AcceptObserver observer = observers.get();
        try {
            counting.onClose(observer.accepted(counting, raw.getRemoteAddress(), tally));
            counting.legacy(observer.legacy());
        } catch (IOException | RuntimeException e) {
            // A socket whose counting cannot be set up must not reach the server uncounted: it is closed instead.
            raw.close();
            throw new IOException("accepted socket refused: its byte counting could not start", e);
        }
        return counting;
    }

    @Override
    public ServerSocketChannel bind(SocketAddress local, int backlog) throws IOException {
        delegate.bind(local, backlog);
        return this;
    }

    @Override
    public <T> ServerSocketChannel setOption(SocketOption<T> name, T value) throws IOException {
        delegate.setOption(name, value);
        return this;
    }

    @Override
    public <T> T getOption(SocketOption<T> name) throws IOException {
        return delegate.getOption(name);
    }

    @Override
    public java.util.Set<SocketOption<?>> supportedOptions() {
        return delegate.supportedOptions();
    }

    @Override
    public ServerSocket socket() {
        return delegate.socket();
    }

    @Override
    public SocketAddress getLocalAddress() throws IOException {
        return delegate.getLocalAddress();
    }

    @Override
    protected void implCloseSelectableChannel() throws IOException {
        delegate.close();
    }

    @Override
    protected void implConfigureBlocking(boolean block) throws IOException {
        delegate.configureBlocking(block);
    }
}
