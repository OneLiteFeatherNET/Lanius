package net.onelitefeather.lanius.sim.paper;

import java.nio.charset.StandardCharsets;

/**
 * The answers of a server to the legacy server list pings (0xFE): the 1.4 to 1.6 form and the beta 1.8 form. Both are
 * a kick packet (0xFF) whose text is UTF-16BE with a length in UTF-16 code units. Pure byte builders.
 */
public final class LegacyPing {

    static final int KICK_PACKET_ID = 0xFF;
    static final String SECTION_SIGN = "§";

    private LegacyPing() {
    }

    /** The 1.4 to 1.6 answer: {@code §1 NUL protocol NUL version NUL motd NUL online NUL max}. */
    public static byte[] legacyResponse(ServerFacts facts, String motd, int online, int max) {
        String text = SECTION_SIGN + "1\0" + facts.protocol() + "\0" + paperVersionName(facts) + "\0"
                + clean(motd) + "\0" + online + "\0" + max;
        return kickPacket(text);
    }

    /** The beta 1.8 answer: {@code motd § online § max}. */
    public static byte[] betaResponse(String motd, int online, int max) {
        return kickPacket(clean(motd) + SECTION_SIGN + online + SECTION_SIGN + max);
    }

    /** The version string of the legacy answer: the same name as the modern status starts with. */
    static String paperVersionName(ServerFacts facts) {
        return "Paper " + facts.mcVersion();
    }

    /** A 0xFF packet: the id, the length in UTF-16 code units as a big-endian short, then the UTF-16BE text. */
    static byte[] kickPacket(String text) {
        byte[] payload = text.getBytes(StandardCharsets.UTF_16BE);
        int units = text.length();
        byte[] packet = new byte[1 + 2 + payload.length];
        packet[0] = (byte) KICK_PACKET_ID;
        packet[1] = (byte) (units >>> 8);
        packet[2] = (byte) units;
        System.arraycopy(payload, 0, packet, 3, payload.length);
        return packet;
    }

    private static String clean(String text) {
        return text.replace('\0', ' ');
    }
}
