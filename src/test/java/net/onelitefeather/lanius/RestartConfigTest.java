package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** LANIUS_RESTART_AT: the default, an empty value that disables the restart, and a refusal that names the variable. */
class RestartConfigTest {

    @Test
    void unsetRestartTimeDefaultsToFourOClock() {
        assertEquals(LocalTime.of(4, 0), LaniusConfig.from(Map.of()).restartAt());
    }

    @Test
    void emptyRestartTimeDisablesTheRestart() {
        assertNull(LaniusConfig.from(Map.of("LANIUS_RESTART_AT", "")).restartAt(), "empty means no restart");
    }

    @Test
    void explicitRestartTimeIsParsed() {
        assertEquals(LocalTime.of(3, 30), LaniusConfig.from(Map.of("LANIUS_RESTART_AT", "03:30")).restartAt());
    }

    @Test
    void invalidRestartTimeRefusesToStartAndNamesTheVariable() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_RESTART_AT", "4 am")));

        assertTrue(refused.getMessage().contains("LANIUS_RESTART_AT"), refused.getMessage());
    }

    @Test
    void aTimeWithoutLeadingZeroOrWithSecondsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> LaniusConfig.from(Map.of("LANIUS_RESTART_AT", "4:00")));
        assertThrows(IllegalArgumentException.class, () -> LaniusConfig.from(Map.of("LANIUS_RESTART_AT", "04:00:00")));
    }
}
