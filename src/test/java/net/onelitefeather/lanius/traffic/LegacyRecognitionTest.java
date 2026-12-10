package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The first-read rule of the legacy server list ping, on byte arrays only. */
class LegacyRecognitionTest {

    private static final byte FE = (byte) 0xFE;
    private static final byte FA = (byte) 0xFA;

    @Test
    void firstReadOfOneFeByteIsTheBetaPing() {
        assertEquals(Optional.of(LegacyRecognition.Kind.BETA), LegacyRecognition.recognize(new byte[] {FE}));
    }

    @Test
    void firstReadOfFeAndOneIsThe14Ping() {
        assertEquals(Optional.of(LegacyRecognition.Kind.LEGACY_1_4), LegacyRecognition.recognize(new byte[] {FE, 0x01}));
    }

    @Test
    void firstReadOfFeOneFaIsThe16PingWhateverFollows() {
        assertEquals(Optional.of(LegacyRecognition.Kind.LEGACY_1_6),
                LegacyRecognition.recognize(new byte[] {FE, 0x01, FA}));
    }

    @Test
    void modernHandshakeOfTwoHundredFiftyFourBytesIsNotLegacy() {
        // A VarInt length of 254 is 0xFE 0x01, and the packet id 0x00 follows: this is a modern handshake.
        assertTrue(LegacyRecognition.recognize(new byte[] {FE, 0x01, 0x00}).isEmpty());
    }

    @Test
    void feOneFollowedByAnotherByteIsNotLegacy() {
        assertTrue(LegacyRecognition.recognize(new byte[] {FE, 0x01, 0x05}).isEmpty());
    }

    @Test
    void anyOtherFirstByteIsNotLegacy() {
        assertTrue(LegacyRecognition.recognize(new byte[] {0x00, 0x01, FA}).isEmpty(), "a modern packet of length zero");
        assertTrue(LegacyRecognition.recognize(new byte[] {(byte) 0xFF}).isEmpty(), "a kick packet is not a request");
    }

    @Test
    void emptyReadIsNotLegacy() {
        assertTrue(LegacyRecognition.recognize(new byte[0]).isEmpty(), "no byte means no decision yet");
    }

    @Test
    void contractNamesAreTheBoundedPingKinds() {
        assertEquals("beta", LegacyRecognition.Kind.BETA.contractName());
        assertEquals("legacy_1_4", LegacyRecognition.Kind.LEGACY_1_4.contractName());
        assertEquals("legacy_1_6", LegacyRecognition.Kind.LEGACY_1_6.contractName());
    }
}
