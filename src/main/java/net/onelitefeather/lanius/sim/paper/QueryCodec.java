package net.onelitefeather.lanius.sim.paper;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.random.RandomGenerator;

/**
 * Packets of the GameSpy4 query protocol: request parsing and response building, without sockets or state beyond the
 * challenge tokens. The encodings follow the Minecraft wiki: requests start with 0xFE 0xFD, responses echo the session
 * identifier, and the full stat has a key/value section followed by the player section.
 */
public final class QueryCodec {

    static final int MAGIC_FIRST = 0xFE;
    static final int MAGIC_SECOND = 0xFD;
    static final int TYPE_STAT = 0x00;
    static final int TYPE_HANDSHAKE = 0x09;
    static final int HANDSHAKE_LENGTH = 7;
    static final int BASIC_LENGTH = 11;
    static final int FULL_LENGTH = 15;
    static final String GAMETYPE = "SMP";
    static final String GAME_ID = "MINECRAFT";
    static final String MAP = "world";

    private QueryCodec() {
    }

    /** The kind of a request, named as the {@code query.kind} of the record. */
    public enum Kind {
        HANDSHAKE("handshake"), BASIC("basic"), FULL("full"), INVALID("invalid");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** A parsed request. The token is meaningful for stat requests only. */
    public record Request(Kind kind, int sessionId, int token) {
    }

    /** What a response reports, taken from the same sources as the status ping. */
    public record Snapshot(ServerFacts facts, String motd, int online, int max, int port, String hostIp,
                           List<String> names) {
    }

    /** Parses one datagram. Anything that is not one of the three request shapes is {@link Kind#INVALID}. */
    public static Request parse(byte[] data, int length) {
        if (length < HANDSHAKE_LENGTH || (data[0] & 0xFF) != MAGIC_FIRST || (data[1] & 0xFF) != MAGIC_SECOND) {
            return new Request(Kind.INVALID, 0, 0);
        }
        int type = data[2] & 0xFF;
        int sessionId = readInt(data, 3);
        if (type == TYPE_HANDSHAKE && length == HANDSHAKE_LENGTH) {
            return new Request(Kind.HANDSHAKE, sessionId, 0);
        }
        if (type == TYPE_STAT && length == BASIC_LENGTH) {
            return new Request(Kind.BASIC, sessionId, readInt(data, 7));
        }
        if (type == TYPE_STAT && length == FULL_LENGTH) {
            return new Request(Kind.FULL, sessionId, readInt(data, 7));
        }
        return new Request(Kind.INVALID, sessionId, 0);
    }

    /** The challenge answer: the type, the session identifier, and the token as a decimal string. */
    public static byte[] handshakeResponse(int sessionId, int token) {
        Bytes out = new Bytes();
        out.write(TYPE_HANDSHAKE);
        out.writeInt(sessionId);
        out.writeString(Integer.toString(token));
        return out.toArray();
    }

    /** The basic stat answer: motd, gametype, map, counts, the port (little-endian) and the host address. */
    public static byte[] basicResponse(int sessionId, Snapshot snapshot) {
        Bytes out = new Bytes();
        out.write(TYPE_STAT);
        out.writeInt(sessionId);
        out.writeString(snapshot.motd());
        out.writeString(GAMETYPE);
        out.writeString(MAP);
        out.writeString(Integer.toString(snapshot.online()));
        out.writeString(Integer.toString(snapshot.max()));
        out.writeShortLittleEndian(snapshot.port());
        out.writeString(snapshot.hostIp());
        return out.toArray();
    }

    /**
     * The full stat answer: the header with {@code splitnum}, the key/value section, the {@code player_} section with the
     * names of the online population, and a terminating NUL.
     */
    public static byte[] fullResponse(int sessionId, Snapshot snapshot) {
        Bytes out = new Bytes();
        out.write(TYPE_STAT);
        out.writeInt(sessionId);
        out.writeBytes("splitnum\0".getBytes(StandardCharsets.US_ASCII));
        out.write(0x80);
        out.write(0x00);
        writePair(out, "hostname", snapshot.motd());
        writePair(out, "gametype", GAMETYPE);
        writePair(out, "game_id", GAME_ID);
        writePair(out, "version", snapshot.facts().mcVersion());
        writePair(out, "plugins", "Paper on " + snapshot.facts().mcVersion() + ": " + SimulatedPlugin.queryList());
        writePair(out, "map", MAP);
        writePair(out, "numplayers", Integer.toString(snapshot.online()));
        writePair(out, "maxplayers", Integer.toString(snapshot.max()));
        writePair(out, "hostport", Integer.toString(snapshot.port()));
        writePair(out, "hostip", snapshot.hostIp());
        out.write(0x00);
        out.write(0x01);
        out.writeBytes("player_\0\0".getBytes(StandardCharsets.US_ASCII));
        for (String name : snapshot.names()) {
            out.writeString(name);
        }
        out.write(0x00);
        return out.toArray();
    }

    private static void writePair(Bytes out, String key, String value) {
        out.writeString(key);
        out.writeString(value);
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24) | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
    }

    /**
     * The challenge tokens of the handshake. A token is valid for the address that asked for it, for thirty seconds
     * on the injected clock, and only once it was issued.
     */
    public static final class Challenges {

        static final Duration LIFETIME = Duration.ofSeconds(30);
        private static final int SWEEP_THRESHOLD = 4096;

        private record Issued(int token, Instant at) {
        }

        private final Clock clock;
        private final RandomGenerator random;
        private final Map<InetAddress, Issued> issued = new ConcurrentHashMap<>();

        public Challenges(Clock clock, RandomGenerator random) {
            this.clock = clock;
            this.random = random;
        }

        /** Issues a new token for the address, replacing an earlier one. */
        public int issue(InetAddress source) {
            Instant now = clock.instant();
            if (issued.size() > SWEEP_THRESHOLD) {
                sweep(now);
            }
            int token = random.nextInt(1, Integer.MAX_VALUE);
            issued.put(source, new Issued(token, now));
            return token;
        }

        /** Whether the token was issued to this address and has not expired. */
        public boolean accept(InetAddress source, int token) {
            Issued entry = issued.get(source);
            if (entry == null || entry.token() != token) {
                return false;
            }
            return !expired(entry, clock.instant());
        }

        private void sweep(Instant now) {
            Iterator<Issued> entries = issued.values().iterator();
            while (entries.hasNext()) {
                if (expired(entries.next(), now)) {
                    entries.remove();
                }
            }
        }

        private static boolean expired(Issued entry, Instant now) {
            return Duration.between(entry.at(), now).compareTo(LIFETIME) > 0;
        }
    }

    /** A growable buffer with the NUL-terminated string encoding of the protocol. */
    private static final class Bytes {
        private final List<Byte> bytes = new ArrayList<>();

        void write(int value) {
            bytes.add((byte) value);
        }

        void writeInt(int value) {
            write(value >>> 24);
            write(value >>> 16);
            write(value >>> 8);
            write(value);
        }

        void writeShortLittleEndian(int value) {
            write(value);
            write(value >>> 8);
        }

        void writeBytes(byte[] values) {
            for (byte value : values) {
                bytes.add(value);
            }
        }

        void writeString(String text) {
            writeBytes(text.replace('\0', ' ').getBytes(StandardCharsets.UTF_8));
            write(0);
        }

        byte[] toArray() {
            byte[] out = new byte[bytes.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = bytes.get(i);
            }
            return out;
        }
    }
}
