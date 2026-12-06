package net.onelitefeather.lanius.traffic;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Payload bytes of one accepted socket, per direction. Adds come from the socket threads; {@link #takeDelta()}
 * is called by the session and returns what was added since its previous call.
 */
public final class ByteTally {

    /** The bytes added since the previous {@link #takeDelta()}, per direction. */
    public record Delta(long inbound, long outbound) {
    }

    private final AtomicLong inbound = new AtomicLong();
    private final AtomicLong outbound = new AtomicLong();
    private long reportedInbound;
    private long reportedOutbound;

    public void addInbound(long bytes) {
        if (bytes > 0) {
            inbound.addAndGet(bytes);
        }
    }

    public void addOutbound(long bytes) {
        if (bytes > 0) {
            outbound.addAndGet(bytes);
        }
    }

    public long inbound() {
        return inbound.get();
    }

    public long outbound() {
        return outbound.get();
    }

    /** Synchronised so that two callers never report the same bytes twice. */
    public synchronized Delta takeDelta() {
        long totalInbound = inbound.get();
        long totalOutbound = outbound.get();
        Delta delta = new Delta(totalInbound - reportedInbound, totalOutbound - reportedOutbound);
        reportedInbound = totalInbound;
        reportedOutbound = totalOutbound;
        return delta;
    }
}
