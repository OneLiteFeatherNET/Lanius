package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.ProtocolFamily;
import java.nio.channels.DatagramChannel;
import java.nio.channels.Pipe;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.AbstractSelector;
import java.nio.channels.spi.SelectorProvider;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Registered through META-INF/services, so the JDK loads it as the {@link SelectorProvider}. Minestom opens its
 * server socket through the provider, and every socket that server accepts is counted. Every other operation,
 * including outbound sockets, goes to the platform provider unchanged.
 *
 * <p>The platform provider is {@code sun.nio.ch.DefaultSelectorProvider}, which is internal. It is reached by
 * reflection, so the build compiles without {@code --add-exports}; the JVM must still be started with
 * {@code --add-exports java.base/sun.nio.ch=ALL-UNNAMED}, or the provider fails to load and the process stops.
 *
 * <p>The JDK creates this provider once, with no arguments, so the observer is read from a static seam that
 * {@link #install(AcceptObserver)} sets at startup. Tests build the provider with an explicit delegate and observer.
 */
public final class CountingSelectorProvider extends SelectorProvider {

    private static volatile AcceptObserver active = AcceptObserver.NONE;

    private final SelectorProvider delegate;
    private final Supplier<AcceptObserver> observers;

    public CountingSelectorProvider() {
        this(platformProvider(), () -> active);
    }

    CountingSelectorProvider(SelectorProvider delegate, Supplier<AcceptObserver> observers) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.observers = Objects.requireNonNull(observers, "observers");
    }

    /** Sets the observer of every socket accepted from now on. Called once by the honeypot at startup. */
    public static void install(AcceptObserver observer) {
        active = Objects.requireNonNull(observer, "observer");
    }

    @Override
    public DatagramChannel openDatagramChannel() throws IOException {
        return delegate.openDatagramChannel();
    }

    @Override
    public DatagramChannel openDatagramChannel(ProtocolFamily family) throws IOException {
        return delegate.openDatagramChannel(family);
    }

    @Override
    public Pipe openPipe() throws IOException {
        return delegate.openPipe();
    }

    @Override
    public AbstractSelector openSelector() throws IOException {
        return delegate.openSelector();
    }

    @Override
    public ServerSocketChannel openServerSocketChannel() throws IOException {
        return new CountingServerSocketChannel(this, delegate.openServerSocketChannel(), observers);
    }

    @Override
    public ServerSocketChannel openServerSocketChannel(ProtocolFamily family) throws IOException {
        return new CountingServerSocketChannel(this, delegate.openServerSocketChannel(family), observers);
    }

    @Override
    public SocketChannel openSocketChannel() throws IOException {
        return delegate.openSocketChannel();
    }

    @Override
    public SocketChannel openSocketChannel(ProtocolFamily family) throws IOException {
        return delegate.openSocketChannel(family);
    }

    private static SelectorProvider platformProvider() {
        try {
            Class<?> type = Class.forName("sun.nio.ch.DefaultSelectorProvider");
            Method get = type.getMethod("get");
            return (SelectorProvider) get.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Byte counting needs the JVM flag --add-exports java.base/sun.nio.ch=ALL-UNNAMED", e);
        }
    }
}
