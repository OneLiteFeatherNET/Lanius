package net.onelitefeather.lanius.sim.paper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.time.Clock;
import java.util.List;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * The GameSpy4 UDP query of the simulated server, on one virtual thread. It is only started when the integrator enables
 * the query; this class does not read the configuration itself. Every parsed request is reported to the listener, which
 * decides what is recorded (for example, only requests from public sources).
 */
public final class QueryServer implements AutoCloseable {

    /** Receives one call per parsed request; {@code kind} is one of handshake, basic, full or invalid. */
    public interface QueryListener {
        void onQuery(InetSocketAddress source, String kind);
    }

    private static final int MAX_DATAGRAM = 1472;

    private final ServerFacts facts;
    private final Supplier<RosterView> roster;
    private final String motd;
    private final int port;
    private final QueryListener listener;
    private final QueryCodec.Challenges challenges;
    private volatile DatagramChannel channel;

    public QueryServer(ServerFacts facts, Supplier<RosterView> roster, String motd, int port,
                       QueryListener listener) {
        this(facts, roster, motd, port, listener, Clock.systemUTC(), RandomGenerator.getDefault());
    }

    public QueryServer(ServerFacts facts, Supplier<RosterView> roster, String motd, int port,
                       QueryListener listener, Clock clock, RandomGenerator random) {
        this.facts = facts;
        this.roster = roster;
        this.motd = motd;
        this.port = port;
        this.listener = listener;
        this.challenges = new QueryCodec.Challenges(clock, random);
    }

    /** Binds the UDP port and starts the receive loop on a virtual thread. */
    public void start() throws IOException {
        DatagramChannel opened = DatagramChannel.open();
        try {
            opened.bind(new InetSocketAddress(port));
        } catch (IOException e) {
            opened.close();
            throw e;
        }
        channel = opened;
        Thread.ofVirtual().name("lanius-query").start(this::receiveLoop);
    }

    /** Closes the port; the receive loop ends with the channel. */
    @Override
    public void close() throws IOException {
        DatagramChannel open = channel;
        if (open != null) {
            open.close();
        }
    }

    private void receiveLoop() {
        ByteBuffer buffer = ByteBuffer.allocate(MAX_DATAGRAM);
        while (channel != null && channel.isOpen()) {
            try {
                buffer.clear();
                SocketAddress from = channel.receive(buffer);
                if (from instanceof InetSocketAddress source) {
                    handle(source, buffer.array(), buffer.position());
                }
            } catch (IOException e) {
                if (channel == null || !channel.isOpen()) {
                    return;
                }
            }
        }
    }

    void handle(InetSocketAddress source, byte[] data, int length) throws IOException {
        QueryCodec.Request request = QueryCodec.parse(data, length);
        byte[] reply = answer(request, source.getAddress());
        listener.onQuery(source, request.kind().label());
        if (reply != null && channel != null) {
            channel.send(ByteBuffer.wrap(reply), source);
        }
    }

    /** The answer to a parsed request, or null when there is none to give. */
    byte[] answer(QueryCodec.Request request, InetAddress source) {
        return switch (request.kind()) {
            case HANDSHAKE -> QueryCodec.handshakeResponse(request.sessionId(), challenges.issue(source));
            case BASIC -> challenges.accept(source, request.token())
                    ? QueryCodec.basicResponse(request.sessionId(), snapshot()) : null;
            case FULL -> challenges.accept(source, request.token())
                    ? QueryCodec.fullResponse(request.sessionId(), snapshot()) : null;
            case INVALID -> null;
        };
    }

    private QueryCodec.Snapshot snapshot() {
        RosterView view = roster.get();
        List<String> names = view.entries().stream().map(RosterView.RosterEntry::name).toList();
        return new QueryCodec.Snapshot(facts, motd, view.online(), view.max(), port, hostIp(), names);
    }

    private String hostIp() {
        DatagramChannel open = channel;
        if (open == null) {
            return "";
        }
        try {
            InetAddress address = ((InetSocketAddress) open.getLocalAddress()).getAddress();
            return address.isAnyLocalAddress() ? "" : address.getHostAddress();
        } catch (IOException e) {
            return "";
        }
    }
}
