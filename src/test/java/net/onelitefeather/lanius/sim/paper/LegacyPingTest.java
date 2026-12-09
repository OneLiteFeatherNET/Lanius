package net.onelitefeather.lanius.sim.paper;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LegacyPingTest {

    private static final ServerFacts FACTS = new ServerFacts("1.21.11", 774, 1234, "a1b2c3d", "Lanius");

    /** Reads a 0xFF kick packet back: the id, the UTF-16 length, and the UTF-16BE text. */
    private static String decodeKick(byte[] packet) {
        assertEquals((byte) 0xFF, packet[0], "kick packet id");
        int units = ((packet[1] & 0xFF) << 8) | (packet[2] & 0xFF);
        String text = new String(packet, 3, packet.length - 3, StandardCharsets.UTF_16BE);
        assertEquals(units, text.length(), "length field counts UTF-16 code units");
        return text;
    }

    @Test
    void legacyAnswerCarriesSectionSignProtocolVersionMotdCountAndMax() {
        String text = decodeKick(LegacyPing.legacyResponse(FACTS, "Lanius", 12, 200));

        assertEquals("§1\u0000774\u0000Paper 1.21.11\u0000Lanius\u000012\u0000200", text);
    }

    @Test
    void legacyAnswerIsAKickPacketWithTheLengthOfItsText() {
        byte[] packet = LegacyPing.legacyResponse(FACTS, "Lanius", 12, 200);

        assertEquals(3 + 2 * "§1\u0000774\u0000Paper 1.21.11\u0000Lanius\u000012\u0000200".length(), packet.length);
    }

    @Test
    void betaAnswerIsMotdSectionOnlineSectionMax() {
        String text = decodeKick(LegacyPing.betaResponse("Lanius", 12, 200));

        assertEquals("Lanius§12§200", text);
    }

    @Test
    void legacyAnswerReplacesNulInTheMotd() {
        String text = decodeKick(LegacyPing.legacyResponse(FACTS, "A\0B", 1, 2));

        assertEquals("§1\u0000774\u0000Paper 1.21.11\u0000A B\u00001\u00002", text);
    }

    @Test
    void legacyAnswerBytesStartWithTheKickIdAndBigEndianLength() {
        byte[] packet = LegacyPing.betaResponse("ab", 1, 2);
        String text = "ab§1§2";

        assertEquals(0xFF, packet[0] & 0xFF);
        assertEquals(text.length(), ((packet[1] & 0xFF) << 8) | (packet[2] & 0xFF));
        assertEquals(Arrays.toString(text.getBytes(StandardCharsets.UTF_16BE)),
                Arrays.toString(Arrays.copyOfRange(packet, 3, packet.length)));
    }
}
