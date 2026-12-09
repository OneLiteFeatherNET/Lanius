package net.onelitefeather.lanius.sim.paper;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryCodecTest {

    private static final ServerFacts FACTS = new ServerFacts("1.21.11", 774, 1234, "a1b2c3d", "Lanius");
    private static final QueryCodec.Snapshot SNAPSHOT = new QueryCodec.Snapshot(FACTS, "Lanius", 12, 200, 25565,
            "10.0.0.5", List.of("Bravo", "Kaelin"));
    private static final InetAddress SOURCE = address(203, 0, 113, 9);

    private static InetAddress address(int a, int b, int c, int d) {
        try {
            return InetAddress.getByAddress(new byte[] {(byte) a, (byte) b, (byte) c, (byte) d});
        } catch (java.net.UnknownHostException e) {
            throw new AssertionError(e);
        }
    }

    private static byte[] packet(int... bytes) {
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) bytes[i];
        }
        return out;
    }

    /** Splits a response into its NUL-terminated strings, starting at the offset. */
    private static List<String> strings(byte[] data, int offset) {
        List<String> out = new ArrayList<>();
        int start = offset;
        for (int i = offset; i < data.length; i++) {
            if (data[i] == 0) {
                out.add(new String(data, start, i - start, StandardCharsets.UTF_8));
                start = i + 1;
            }
        }
        return out;
    }

    /** A clock the test moves by hand. */
    private static final class ManualClock extends Clock {
        private Instant now = Instant.parse("2026-12-09T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void handshakeRequestIsParsedWithItsSessionIdentifier() {
        QueryCodec.Request request = QueryCodec.parse(packet(0xFE, 0xFD, 0x09, 0, 0, 0, 1), 7);

        assertEquals(QueryCodec.Kind.HANDSHAKE, request.kind());
        assertEquals(1, request.sessionId());
    }

    @Test
    void handshakeAnswerCarriesTheTokenAsDecimalText() {
        byte[] response = QueryCodec.handshakeResponse(1, 4242);

        assertArrayEquals(packet(0x09, 0, 0, 0, 1, '4', '2', '4', '2', 0), response);
    }

    @Test
    void basicStatRequestCarriesTheToken() {
        QueryCodec.Request request = QueryCodec.parse(packet(0xFE, 0xFD, 0x00, 0, 0, 0, 1, 0, 0, 0x10, 0x20), 11);

        assertEquals(QueryCodec.Kind.BASIC, request.kind());
        assertEquals(0x1020, request.token());
    }

    @Test
    void basicStatAnswerHasTheFieldsInOrderWithLittleEndianPort() {
        byte[] response = QueryCodec.basicResponse(1, SNAPSHOT);

        ByteArrayOutputStream expected = new ByteArrayOutputStream();
        expected.writeBytes(new byte[] {0x00, 0, 0, 0, 1});
        expected.writeBytes("Lanius\0SMP\0world\0" .getBytes(StandardCharsets.UTF_8));
        expected.writeBytes("12\u0000200\u0000".getBytes(StandardCharsets.UTF_8));
        expected.writeBytes(new byte[] {(byte) 0xDD, 0x63});
        expected.writeBytes("10.0.0.5\0".getBytes(StandardCharsets.UTF_8));
        assertArrayEquals(expected.toByteArray(), response);
    }

    @Test
    void fullStatRequestHasThePaddingAndIsRecognised() {
        QueryCodec.Request request = QueryCodec.parse(packet(0xFE, 0xFD, 0x00, 0, 0, 0, 1, 0, 0, 0x10, 0x20,
                0, 0, 0, 0), 15);

        assertEquals(QueryCodec.Kind.FULL, request.kind());
        assertEquals(0x1020, request.token());
    }

    @Test
    void fullStatAnswerHasTheSplitnumHeaderKeyValuesAndPlayerSection() {
        byte[] response = QueryCodec.fullResponse(1, SNAPSHOT);
        String text = new String(response, StandardCharsets.ISO_8859_1);

        assertTrue(text.startsWith("\u0000\u0000\u0000\u0000\u0001splitnum\u0000\u0080\u0000"), "header");
        List<String> strings = strings(response, 5 + "splitnum\0".length() + 2);
        int kvEnd = strings.indexOf("");
        List<String> keyValues = strings.subList(0, kvEnd);
        assertEquals(List.of("hostname", "Lanius", "gametype", "SMP", "game_id", "MINECRAFT",
                "version", "1.21.11",
                "plugins", "Paper on 1.21.11: " + SimulatedPlugin.queryList(),
                "map", "world", "numplayers", "12", "maxplayers", "200", "hostport", "25565",
                "hostip", "10.0.0.5"), keyValues);
    }

    @Test
    void fullStatAnswerPlayerSectionListsTheSampleNames() {
        String text = new String(QueryCodec.fullResponse(1, SNAPSHOT), StandardCharsets.ISO_8859_1);

        assertTrue(text.endsWith("\u0001player_\u0000\u0000Bravo\u0000Kaelin\u0000\u0000"), text);
    }

    @Test
    void challengeTokenIsAcceptedWithinThirtySeconds() {
        ManualClock clock = new ManualClock();
        QueryCodec.Challenges challenges = new QueryCodec.Challenges(clock, new Random(3));
        int token = challenges.issue(SOURCE);

        clock.advance(Duration.ofSeconds(30));

        assertTrue(challenges.accept(SOURCE, token));
    }

    @Test
    void expiredChallengeTokenIsRejected() {
        ManualClock clock = new ManualClock();
        QueryCodec.Challenges challenges = new QueryCodec.Challenges(clock, new Random(3));
        int token = challenges.issue(SOURCE);

        clock.advance(Duration.ofSeconds(31));

        assertFalse(challenges.accept(SOURCE, token));
    }

    @Test
    void tokenOfAnotherAddressIsRejected() {
        ManualClock clock = new ManualClock();
        QueryCodec.Challenges challenges = new QueryCodec.Challenges(clock, new Random(3));
        int token = challenges.issue(SOURCE);

        assertFalse(challenges.accept(address(198, 51, 100, 1), token));
    }

    @Test
    void packetWithWrongMagicIsInvalid() {
        QueryCodec.Request request = QueryCodec.parse(packet(0x00, 0xFD, 0x09, 0, 0, 0, 1), 7);

        assertEquals(QueryCodec.Kind.INVALID, request.kind());
    }

    @Test
    void statRequestOfAWrongLengthIsInvalid() {
        QueryCodec.Request request = QueryCodec.parse(packet(0xFE, 0xFD, 0x00, 0, 0, 0, 1, 0, 0), 9);

        assertEquals(QueryCodec.Kind.INVALID, request.kind());
    }

    @Test
    void shortDatagramIsInvalid() {
        assertEquals(QueryCodec.Kind.INVALID, QueryCodec.parse(packet(0xFE, 0xFD), 2).kind());
    }

    @Test
    void invalidKindHasItsQueryLabel() {
        assertEquals("invalid", QueryCodec.Kind.INVALID.label());
    }
}
