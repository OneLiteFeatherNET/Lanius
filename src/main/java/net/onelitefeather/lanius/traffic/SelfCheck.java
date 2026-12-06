package net.onelitefeather.lanius.traffic;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;

/**
 * The startup check that the byte counting applies to the connections Minestom accepts. It runs one status
 * exchange over a loopback socket and reads the counts of that socket. The probe's own socket is never exported:
 * {@link #claims} marks it, and the honeypot writes no record for it.
 */
public final class SelfCheck {

    /** The outcome of the check; the message names the byte counting when it fails. */
    public record Verdict(boolean passed, String message) {
    }

    static final Duration TIMEOUT = Duration.ofSeconds(5);

    /** Local ports of the probes in progress, and the tally each probe's accepted socket reported. */
    private static final Set<Integer> PROBE_PORTS = ConcurrentHashMap.newKeySet();
    private static final Map<Integer, ByteTally> PROBE_TALLIES = new ConcurrentHashMap<>();

    private static final int HANDSHAKE_ID = 0x00;
    private static final int STATUS_REQUEST_ID = 0x00;
    private static final int PING_ID = 0x01;
    private static final int STATUS_INTENT = 1;
    private static final long PING_PAYLOAD = 0x4C414E49L;

    private SelfCheck() {
    }

    /** The pure decision: counting applies only when both directions counted bytes. */
    public static Verdict verdict(long inbound, long outbound) {
        if (inbound > 0 && outbound > 0) {
            return new Verdict(true, "byte counting applies to the accepted connections");
        }
        return new Verdict(false, "byte counting does not apply to the accepted connections: the self-check counted "
                + inbound + " inbound and " + outbound + " outbound bytes. Minestom no longer accepts its sockets "
                + "through CountingSelectorProvider, so lanius.bytes would stay at zero. Refusing to start.");
    }

    /**
     * Called on the accept thread for every accepted socket. Returns true when the socket is the probe's own; its
     * tally is kept for {@link #run} to read.
     */
    public static boolean claims(SocketAddress remote, ByteTally tally) {
        if (!(remote instanceof InetSocketAddress inet) || inet.getAddress() == null
                || !inet.getAddress().isLoopbackAddress() || !PROBE_PORTS.contains(inet.getPort())) {
            return false;
        }
        PROBE_TALLIES.put(inet.getPort(), tally);
        return true;
    }

    /**
     * Runs the status exchange against {@code target} and judges the counts of the accepted socket. Any failure to
     * talk to the honeypot is a failed verdict, not an exception.
     */
    public static Verdict run(InetSocketAddress target) {
        int port = -1;
        try (Socket socket = new Socket()) {
            socket.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            port = socket.getLocalPort();
            PROBE_PORTS.add(port);
            socket.connect(target, (int) TIMEOUT.toMillis());
            socket.setSoTimeout((int) TIMEOUT.toMillis());
            statusExchange(socket);
            ByteTally tally = PROBE_TALLIES.get(port);
            if (tally == null) {
                return verdict(0, 0);
            }
            awaitCounted(tally);
            return verdict(tally.inbound(), tally.outbound());
        } catch (IOException e) {
            return new Verdict(false, "byte counting self-check could not complete a status exchange: " + e.getMessage());
        } finally {
            if (port >= 0) {
                PROBE_PORTS.remove(port);
                PROBE_TALLIES.remove(port);
            }
        }
    }

    /** Handshake, status request, ping: the answers are read so that each reply has been written before the next step. */
    private static void statusExchange(Socket socket) throws IOException {
        OutputStream out = socket.getOutputStream();
        DataInputStream in = new DataInputStream(socket.getInputStream());

        ByteArrayOutputStream handshake = new ByteArrayOutputStream();
        writeVarInt(handshake, HANDSHAKE_ID);
        writeVarInt(handshake, 0);
        writeString(handshake, "localhost");
        handshake.write(0x63);
        handshake.write(0xDD);
        writeVarInt(handshake, STATUS_INTENT);
        writeFrame(out, handshake.toByteArray());

        ByteArrayOutputStream request = new ByteArrayOutputStream();
        writeVarInt(request, STATUS_REQUEST_ID);
        writeFrame(out, request.toByteArray());
        readFrame(in);

        ByteArrayOutputStream ping = new ByteArrayOutputStream();
        writeVarInt(ping, PING_ID);
        for (int shift = 56; shift >= 0; shift -= 8) {
            ping.write((int) (PING_PAYLOAD >>> shift));
        }
        writeFrame(out, ping.toByteArray());
        readFrame(in);
        out.flush();
    }

    /** The counts of the probe are complete once its pong was read; this only waits out the last write's bookkeeping. */
    private static void awaitCounted(ByteTally tally) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while ((tally.inbound() == 0 || tally.outbound() == 0) && System.nanoTime() < deadline) {
            LockSupport.parkNanos(1_000_000L);
        }
    }

    private static void writeFrame(OutputStream out, byte[] payload) throws IOException {
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        writeVarInt(frame, payload.length);
        frame.write(payload);
        out.write(frame.toByteArray());
        out.flush();
    }

    private static void readFrame(DataInputStream in) throws IOException {
        int length = readVarInt(in);
        if (length < 0 || length > 1 << 20) {
            throw new IOException("unexpected frame length " + length);
        }
        in.readFully(new byte[length]);
    }

    private static void writeString(ByteArrayOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        int rest = value;
        do {
            int bits = rest & 0x7F;
            rest >>>= 7;
            out.write(rest != 0 ? bits | 0x80 : bits);
        } while (rest != 0);
    }

    private static int readVarInt(InputStream in) throws IOException {
        int value = 0;
        int position = 0;
        int current;
        do {
            current = in.read();
            if (current < 0) {
                throw new IOException("connection closed inside a VarInt");
            }
            value |= (current & 0x7F) << position;
            position += 7;
            if (position > 35) {
                throw new IOException("VarInt too long");
            }
        } while ((current & 0x80) != 0);
        return value;
    }
}
