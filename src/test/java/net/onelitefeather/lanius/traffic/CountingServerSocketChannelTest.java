package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.net.SocketAddress;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CountingServerSocketChannelTest {

    private final FakeSelectorProvider provider = new FakeSelectorProvider();
    private final List<SocketChannel> observedChannels = new ArrayList<>();
    private final List<ByteTally> observedTallies = new ArrayList<>();
    private final List<Boolean> closeActions = new ArrayList<>();
    private final AcceptObserver observer = (channel, remote, tally) -> {
        observedChannels.add(channel);
        observedTallies.add(tally);
        return () -> closeActions.add(true);
    };
    private final CountingServerSocketChannel server = new CountingServerSocketChannel(provider, provider.server, () -> observer);

    @Test
    void acceptReturnsACountingChannelAndHandsItsTallyToTheObserver() throws Exception {
        SocketAddress remote = new InetSocketAddress("198.51.100.1", 40_000);
        provider.server.next = new FakeSocketChannel(provider, remote);

        SocketChannel accepted = server.accept();

        assertInstanceOf(CountingSocketChannel.class, accepted, "an accepted socket must be wrapped");
        assertSame(accepted, observedChannels.get(0), "the observer must receive the channel the caller gets");
        assertEquals(1, observedTallies.size(), "every accepted socket must be registered once");
    }

    @Test
    void bytesReadFromTheAcceptedChannelLandInTheTallyTheObserverGot() throws Exception {
        FakeSocketChannel peer = new FakeSocketChannel(provider, new InetSocketAddress("198.51.100.1", 40_000));
        peer.readResult = 9;
        provider.server.next = peer;
        SocketChannel accepted = server.accept();

        accepted.read(ByteBuffer.allocate(16));

        assertEquals(9L, observedTallies.get(0).inbound(), "the observer's tally must be the one the channel counts into");
    }

    @Test
    void closingTheAcceptedChannelRunsTheObserversCloseActionOnce() throws Exception {
        provider.server.next = new FakeSocketChannel(provider, new InetSocketAddress("198.51.100.1", 40_000));
        SocketChannel accepted = server.accept();

        accepted.close();
        accepted.close();

        assertEquals(1, closeActions.size(), "the close action must run exactly once, however often close is called");
        assertFalse(accepted.isOpen(), "the accepted channel must be closed");
    }

    @Test
    void nullAcceptInNonBlockingModeReturnsNullAndRegistersNothing() throws Exception {
        provider.server.next = null;

        assertNull(server.accept(), "a null accept must stay null for the caller");
        assertTrue(observedChannels.isEmpty(), "no socket was accepted, so the observer must not be called");
    }
}
