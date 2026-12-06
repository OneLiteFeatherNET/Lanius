package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.net.ProtocolFamily;
import java.net.StandardProtocolFamily;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class CountingSelectorProviderTest {

    private final FakeSelectorProvider delegate = new FakeSelectorProvider();
    private final CountingSelectorProvider provider = new CountingSelectorProvider(delegate, () -> AcceptObserver.NONE);

    @Test
    void serverSocketChannelIsCounting() throws Exception {
        assertInstanceOf(CountingServerSocketChannel.class, provider.openServerSocketChannel());
    }

    @Test
    void serverSocketChannelWithFamilyIsCounting() throws Exception {
        assertInstanceOf(CountingServerSocketChannel.class, provider.openServerSocketChannel(StandardProtocolFamily.INET));
    }

    @Test
    void outboundSocketChannelIsPassedThroughUnwrapped() throws Exception {
        assertSame(delegate.client, provider.openSocketChannel(), "outbound sockets, such as the OTLP client, must not be wrapped");
    }

    @Test
    void datagramChannelIsAskedOfTheDelegate() throws Exception {
        provider.openDatagramChannel();
        provider.openDatagramChannel((ProtocolFamily) StandardProtocolFamily.INET);

        assertEquals(2, delegate.datagramCalls, "datagram channels must go straight to the delegate");
    }

    @Test
    void pipeIsAskedOfTheDelegateAndItsResultIsReturned() throws Exception {
        assertNull(provider.openPipe(), "the delegate's result must be returned as is");
        assertEquals(1, delegate.pipeCalls, "pipes must go straight to the delegate");
    }

    @Test
    void selectorIsAskedOfTheDelegateAndItsResultIsReturned() throws Exception {
        assertNull(provider.openSelector(), "the delegate's result must be returned as is");
        assertEquals(1, delegate.selectorCalls, "selectors must go straight to the delegate");
    }
}
