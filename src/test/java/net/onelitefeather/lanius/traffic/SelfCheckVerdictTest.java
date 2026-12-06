package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelfCheckVerdictTest {

    @Test
    void noInboundBytesFailsAndTheMessageNamesTheByteCounting() {
        SelfCheck.Verdict verdict = SelfCheck.verdict(0, 120);

        assertFalse(verdict.passed(), "a check that counted no inbound bytes must fail");
        assertTrue(verdict.message().contains("byte counting"), "the failure must name the byte counting: " + verdict.message());
    }

    @Test
    void noOutboundBytesFailsAndTheMessageNamesTheByteCounting() {
        SelfCheck.Verdict verdict = SelfCheck.verdict(120, 0);

        assertFalse(verdict.passed(), "a check that counted no outbound bytes must fail");
        assertTrue(verdict.message().contains("byte counting"), "the failure must name the byte counting: " + verdict.message());
    }

    @Test
    void bytesInBothDirectionsPass() {
        assertTrue(SelfCheck.verdict(1, 1).passed(), "counting in both directions is the normal start");
    }
}
