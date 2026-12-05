package net.onelitefeather.lanius;

import java.nio.charset.StandardCharsets;

/** Decodes the payload of a {@code minecraft:brand} plugin message. */
final class ClientBrand {

    private ClientBrand() {
    }

    /**
     * The payload is a length-prefixed UTF-8 string (VarInt length, then bytes). A payload that does not
     * carry a matching length is taken as raw text.
     */
    static String decode(byte[] payload) {
        if (payload.length == 0) {
            return "";
        }
        int length = 0;
        int position = 0;
        for (int shift = 0; ; shift += 7) {
            if (position >= payload.length || shift > 28) {
                return raw(payload);
            }
            int current = payload[position++] & 0xFF;
            length |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                break;
            }
        }
        if (length == payload.length - position) {
            return new String(payload, position, length, StandardCharsets.UTF_8);
        }
        return raw(payload);
    }

    private static String raw(byte[] payload) {
        return new String(payload, StandardCharsets.UTF_8);
    }
}
