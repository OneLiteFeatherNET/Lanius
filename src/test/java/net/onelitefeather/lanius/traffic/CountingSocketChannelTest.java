package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CountingSocketChannelTest {

    private final FakeSelectorProvider provider = new FakeSelectorProvider();
    private final FakeSocketChannel delegate = new FakeSocketChannel(provider, new InetSocketAddress("198.51.100.1", 40_000));
    private final ByteTally tally = new ByteTally();
    private final CountingSocketChannel channel = new CountingSocketChannel(provider, delegate, tally);

    @Test
    void singleReadReturnsTheDelegatesCountAndAddsItInbound() throws Exception {
        delegate.readResult = 512;

        int count = channel.read(ByteBuffer.allocate(1024));

        assertEquals(512, count, "the count must pass through unchanged");
        assertEquals(512L, tally.inbound(), "the read count must be added to the inbound total");
        assertEquals(0L, tally.outbound(), "a read must not touch the outbound total");
    }

    @Test
    void scatteringReadReturnsTheDelegatesCountAndAddsItInbound() throws Exception {
        delegate.readResult = 300;

        long count = channel.read(new ByteBuffer[] {ByteBuffer.allocate(100), ByteBuffer.allocate(200)}, 0, 2);

        assertEquals(300L, count, "the count must pass through unchanged");
        assertEquals(300L, tally.inbound(), "the scattering read must be added to the inbound total");
    }

    @Test
    void singleWriteReturnsTheDelegatesCountAndAddsItOutbound() throws Exception {
        delegate.writeResult = 88;

        int count = channel.write(ByteBuffer.allocate(88));

        assertEquals(88, count, "the count must pass through unchanged");
        assertEquals(88L, tally.outbound(), "the write count must be added to the outbound total");
        assertEquals(0L, tally.inbound(), "a write must not touch the inbound total");
    }

    @Test
    void gatheringWriteReturnsTheDelegatesCountAndAddsItOutbound() throws Exception {
        delegate.writeResult = 70;

        long count = channel.write(new ByteBuffer[] {ByteBuffer.allocate(70)}, 0, 1);

        assertEquals(70L, count, "the count must pass through unchanged");
        assertEquals(70L, tally.outbound(), "the gathering write must be added to the outbound total");
    }

    @Test
    void endOfStreamAddsNothing() throws Exception {
        delegate.readResult = -1;

        int count = channel.read(ByteBuffer.allocate(16));

        assertEquals(-1, count, "end of stream must be reported to the caller as is");
        assertEquals(0L, tally.inbound(), "end of stream must not count as bytes");
    }

    @Test
    void closingTheChannelClosesTheDelegate() throws Exception {
        channel.close();

        assertEquals(false, delegate.isOpen(), "closing the wrapper must close the delegate it wraps");
    }
}
