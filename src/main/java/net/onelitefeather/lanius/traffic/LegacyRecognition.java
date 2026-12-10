package net.onelitefeather.lanius.traffic;

import java.util.Optional;

/**
 * Recognises a legacy server list ping from the first bytes of an accepted connection. Only the first read counts:
 * {@code 0xFE} alone is the beta ping, {@code 0xFE 0x01} with nothing after it (or with {@code 0xFA} after it) is the
 * 1.4 to 1.6 ping, and {@code 0xFE 0x01 0xFA} is the 1.6 ping. A modern handshake of 254 bytes starts with
 * {@code 0xFE 0x01 0x00} and is therefore not a legacy request. Pure: no socket is touched.
 */
public final class LegacyRecognition {

    /** The three legacy forms, with the bounded name of the {@code lanius.ping_kind} attribute. */
    public enum Kind {
        BETA("beta"),
        LEGACY_1_4("legacy_1_4"),
        LEGACY_1_6("legacy_1_6");

        private final String contractName;

        Kind(String contractName) {
            this.contractName = contractName;
        }

        public String contractName() {
            return contractName;
        }
    }

    private static final byte MARK = (byte) 0xFE;
    private static final byte LEGACY_VERSION = 0x01;
    private static final byte HOST_MARK = (byte) 0xFA;

    private LegacyRecognition() {
    }

    /**
     * The kind of the legacy request whose first bytes are {@code head}, or empty when the bytes are not a legacy
     * request. Only the first three bytes are looked at; an empty head is no decision.
     */
    public static Optional<Kind> recognize(byte[] head) {
        if (head.length == 0 || head[0] != MARK) {
            return Optional.empty();
        }
        if (head.length == 1) {
            return Optional.of(Kind.BETA);
        }
        if (head[1] != LEGACY_VERSION) {
            return Optional.empty();
        }
        if (head.length == 2) {
            return Optional.of(Kind.LEGACY_1_4);
        }
        return head[2] == HOST_MARK ? Optional.of(Kind.LEGACY_1_6) : Optional.empty();
    }
}
