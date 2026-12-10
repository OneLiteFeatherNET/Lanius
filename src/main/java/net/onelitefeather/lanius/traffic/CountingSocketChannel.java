package net.onelitefeather.lanius.traffic;

import java.io.IOException;
import java.net.SocketAddress;
import java.net.SocketOption;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.channels.spi.SelectorProvider;
import java.util.Optional;
import java.util.Set;

/**
 * An accepted socket that adds the bytes of every read and write to its {@link ByteTally}. Nothing is changed,
 * except the first read of a socket with a {@link LegacyHandler}: a legacy server list ping is answered on the
 * socket, and the read reports end of stream, so the server never decodes the request.
 */
final class CountingSocketChannel extends SocketChannel {

    private final SelectorProvider owner;
    private final SocketChannel delegate;
    private final ByteTally tally;
    private volatile Runnable onClose = () -> {
    };
    private static final int MAX_STALLED_WRITES = 8;
    private volatile LegacyHandler legacy;
    private boolean firstReadPending = true;
    private boolean answered;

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

    /** Set once, by the accepting channel, before the caller sees this channel. A null handler answers nothing. */
    void legacy(LegacyHandler handler) {
        this.legacy = handler;
    }

    @Override
    public int read(ByteBuffer dst) throws IOException {
        if (answered) {
            return -1;
        }
        int start = dst.position();
        int count = delegate.read(dst);
        tally.addInbound(count);
        if (count > 0 && firstReadPending) {
            firstReadPending = false;
            if (answerLegacy(dst, start)) {
                return -1;
            }
        }
        return count;
    }

    /**
     * Answers the first read when it is a legacy request. The bytes of the request are not passed on; the answer is
     * written through this channel, so its bytes are counted as outbound. Returns true when the request was answered.
     */
    private boolean answerLegacy(ByteBuffer dst, int start) throws IOException {
        LegacyHandler handler = legacy;
        if (handler == null) {
            return false;
        }
        int length = Math.min(dst.position() - start, 3);
        byte[] head = new byte[length];
        for (int i = 0; i < length; i++) {
            head[i] = dst.get(start + i);
        }
        Optional<LegacyRecognition.Kind> kind = LegacyRecognition.recognize(head);
        if (kind.isEmpty()) {
            return false;
        }
        byte[] answer = handler.answer(kind.get(), this, delegate.getRemoteAddress());
        answered = true;
        writeAnswer(ByteBuffer.wrap(answer));
        return true;
    }

    /**
     * Writes the answer, giving up after {@link #MAX_STALLED_WRITES} writes in a row that take no byte: a peer that
     * never reads must not hold the reading thread. The request is already recorded, so a short answer changes nothing
     * that is stored.
     */
    private void writeAnswer(ByteBuffer out) throws IOException {
        int stalled = 0;
        while (out.hasRemaining() && stalled < MAX_STALLED_WRITES) {
            stalled = write(out) == 0 ? stalled + 1 : 0;
        }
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
