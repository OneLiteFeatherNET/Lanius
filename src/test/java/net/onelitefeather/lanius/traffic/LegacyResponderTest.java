package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The first read of an accepted channel: a legacy request is answered at the socket, anything else passes on. */
class LegacyResponderTest {

    private static final byte[] ANSWER = {1, 2, 3};

    private final FakeSelectorProvider provider = new FakeSelectorProvider();
    private final FakeSocketChannel delegate =
            new FakeSocketChannel(provider, new InetSocketAddress("198.51.100.1", 40_000));
    private final ByteTally tally = new ByteTally();
    private final List<LegacyRecognition.Kind> asked = new ArrayList<>();

    private LegacyHandler answering(byte[] answer) {
        return (kind, channel, remote) -> {
            asked.add(kind);
            return answer;
        };
    }

    private CountingSocketChannel channel(LegacyHandler handler) {
        CountingSocketChannel channel = new CountingSocketChannel(provider, delegate, tally);
        channel.legacy(handler);
        return channel;
    }

    @Test
    void legacyFirstReadIsAnsweredOnceAndThenEndsTheStream() throws Exception {
        CountingSocketChannel channel = channel(answering(ANSWER));
        delegate.incoming = new byte[] {(byte) 0xFE};

        int first = channel.read(ByteBuffer.allocate(64));
        int second = channel.read(ByteBuffer.allocate(64));

        assertEquals(-1, first, "the reader must see end of stream after a legacy answer");
        assertEquals(-1, second, "the stream stays ended");
        assertArrayEquals(ANSWER, delegate.written.toByteArray(), "the answer is written exactly once");
    }

    @Test
    void theAnswerIsCountedAsOutboundBytesOfTheConnection() throws Exception {
        CountingSocketChannel channel = channel(answering(ANSWER));
        delegate.incoming = new byte[] {(byte) 0xFE, 0x01};

        channel.read(ByteBuffer.allocate(64));

        assertEquals(3L, tally.outbound(), "the legacy answer is part of the connection's outbound bytes");
    }

    @Test
    void theHandlerReceivesTheRecognisedKind() throws Exception {
        CountingSocketChannel channel = channel(answering(ANSWER));
        delegate.incoming = new byte[] {(byte) 0xFE, 0x01, (byte) 0xFA};

        channel.read(ByteBuffer.allocate(64));

        assertEquals(List.of(LegacyRecognition.Kind.LEGACY_1_6), asked);
    }

    @Test
    void aDowntimeAnswerWritesNothingAndStillEndsTheStream() throws Exception {
        CountingSocketChannel channel = channel(answering(new byte[0]));
        delegate.incoming = new byte[] {(byte) 0xFE};

        int count = channel.read(ByteBuffer.allocate(64));

        assertEquals(-1, count, "the connection is closed by the end of stream");
        assertEquals(0, delegate.written.size(), "no answer is written during a downtime");
    }

    @Test
    void aModernHandshakePassesToTheReaderUnchanged() throws Exception {
        CountingSocketChannel channel = channel(answering(ANSWER));
        delegate.incoming = new byte[] {(byte) 0xFE, 0x01, 0x00, 0x05};
        ByteBuffer dst = ByteBuffer.allocate(64);

        int count = channel.read(dst);

        assertEquals(4, count, "the bytes are delivered to Minestom");
        assertEquals(0xFE, dst.get(0) & 0xFF, "the first byte is untouched");
        assertTrue(asked.isEmpty(), "the handler is not asked about a modern handshake");
        assertEquals(0, delegate.written.size(), "nothing is written");
    }

    @Test
    void aZeroByteReadKeepsTheFirstReadDecisionOpen() throws Exception {
        CountingSocketChannel channel = channel(answering(ANSWER));
        delegate.readResult = 0;

        int empty = channel.read(ByteBuffer.allocate(64));
        delegate.readResult = 0;
        delegate.incoming = new byte[] {(byte) 0xFE};
        int count = channel.read(ByteBuffer.allocate(64));

        assertEquals(0, empty, "an empty read passes through");
        assertEquals(-1, count, "the first byte that arrives is still the first read");
        assertEquals(List.of(LegacyRecognition.Kind.BETA), asked);
    }

    @Test
    void aPeerThatNeverReadsDoesNotHoldTheReadingThread() throws Exception {
        CountingSocketChannel channel = channel(answering(ANSWER));
        delegate.incoming = new byte[] {(byte) 0xFE};
        delegate.refusesWrites = true;

        int count = channel.read(ByteBuffer.allocate(64));

        assertEquals(-1, count, "the read returns and the stream ends although nothing could be written");
        assertEquals(0, delegate.written.size(), "no byte is written to a full socket");
        assertEquals(0L, tally.outbound(), "and no outbound byte is counted");
    }

    @Test
    void withoutAHandlerEveryReadPassesThrough() throws Exception {
        CountingSocketChannel channel = new CountingSocketChannel(provider, delegate, tally);
        delegate.incoming = new byte[] {(byte) 0xFE};

        int count = channel.read(ByteBuffer.allocate(64));

        assertEquals(1, count, "a channel without a legacy handler behaves as before");
        assertEquals(0, delegate.written.size());
    }
}
