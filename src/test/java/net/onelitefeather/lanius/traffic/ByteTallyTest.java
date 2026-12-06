package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ByteTallyTest {

    @Test
    void inboundAndOutboundAreKeptSeparately() {
        ByteTally tally = new ByteTally();

        tally.addInbound(4_096);
        tally.addOutbound(17);

        assertEquals(4_096L, tally.inbound(), "inbound total must hold only the inbound bytes");
        assertEquals(17L, tally.outbound(), "outbound total must hold only the outbound bytes");
    }

    @Test
    void zeroAndNegativeCountsAddNothing() {
        ByteTally tally = new ByteTally();

        tally.addInbound(0);
        tally.addOutbound(0);
        tally.addInbound(-1);
        tally.addOutbound(-1);

        assertEquals(0L, tally.inbound(), "an end of stream (-1) or an empty transfer must not change the total");
        assertEquals(0L, tally.outbound(), "an end of stream (-1) or an empty transfer must not change the total");
    }

    @Test
    void concurrentAddsFromTwoThreadsSumExactly() throws InterruptedException {
        ByteTally tally = new ByteTally();
        Thread reader = new Thread(() -> {
            for (int i = 0; i < 100_000; i++) {
                tally.addInbound(3);
            }
        });
        Thread writer = new Thread(() -> {
            for (int i = 0; i < 100_000; i++) {
                tally.addOutbound(5);
            }
        });

        reader.start();
        writer.start();
        reader.join();
        writer.join();

        assertEquals(300_000L, tally.inbound(), "no inbound add may be lost between threads");
        assertEquals(500_000L, tally.outbound(), "no outbound add may be lost between threads");
    }

    @Test
    void takeDeltaReturnsTheIncreaseSinceThePreviousCall() {
        ByteTally tally = new ByteTally();
        tally.addInbound(10);
        tally.addOutbound(20);

        ByteTally.Delta first = tally.takeDelta();
        tally.addInbound(5);
        ByteTally.Delta second = tally.takeDelta();

        assertEquals(new ByteTally.Delta(10, 20), first, "the first delta must be everything counted so far");
        assertEquals(new ByteTally.Delta(5, 0), second, "the second delta must hold only the bytes added since");
    }

    @Test
    void secondTakeDeltaWithoutTrafficReturnsZero() {
        ByteTally tally = new ByteTally();
        tally.addInbound(7);
        tally.takeDelta();

        assertEquals(new ByteTally.Delta(0, 0), tally.takeDelta(), "a delta without new traffic must be zero");
    }

    @Test
    void deltasSumToTheTotals() {
        ByteTally tally = new ByteTally();
        List<ByteTally.Delta> deltas = new ArrayList<>();
        tally.addInbound(1);
        deltas.add(tally.takeDelta());
        tally.addOutbound(2);
        tally.addInbound(3);
        deltas.add(tally.takeDelta());
        tally.addOutbound(4);
        deltas.add(tally.takeDelta());

        long inbound = deltas.stream().mapToLong(ByteTally.Delta::inbound).sum();
        long outbound = deltas.stream().mapToLong(ByteTally.Delta::outbound).sum();
        assertEquals(tally.inbound(), inbound, "the inbound deltas must add up to the inbound total");
        assertEquals(tally.outbound(), outbound, "the outbound deltas must add up to the outbound total");
    }
}
