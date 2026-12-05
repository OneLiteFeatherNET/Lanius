package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientBrandTest {

    @Test
    void decodesLengthPrefixedBrandString() {
        byte[] payload = withLengthPrefix("vanilla");
        assertEquals("vanilla", ClientBrand.decode(payload));
    }

    @Test
    void emptyPayloadDecodesToEmptyBrand() {
        assertEquals("", ClientBrand.decode(new byte[0]));
    }

    @Test
    void payloadWithoutLengthPrefixFallsBackToRawText() {
        byte[] payload = "fabric".getBytes(StandardCharsets.UTF_8);
        assertEquals("fabric", ClientBrand.decode(payload));
    }

    private static byte[] withLengthPrefix(String text) {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[body.length + 1];
        out[0] = (byte) body.length; // single-byte VarInt, valid for lengths below 128
        System.arraycopy(body, 0, out, 1, body.length);
        return out;
    }
}
