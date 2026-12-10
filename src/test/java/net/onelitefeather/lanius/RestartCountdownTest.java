package net.onelitefeather.lanius;

import net.onelitefeather.lanius.sim.population.Restart;
import net.onelitefeather.lanius.sim.population.RestartCountdown;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The countdown lines: once per date and threshold, and none for the thresholds a process starts after. */
class RestartCountdownTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final Restart DAILY = new Restart(LocalTime.of(4, 0), BERLIN, 7L);
    private static final Instant MORNING_BEFORE = Instant.parse("2026-12-10T02:44:00Z");
    private static final Instant RESTART = Instant.parse("2026-12-10T03:00:00Z");

    @Test
    void thresholdsOfFifteenFiveOneMinutesAndTenToOneSecondsAreAnnouncedOnce() {
        RestartCountdown countdown = new RestartCountdown(DAILY, MORNING_BEFORE);
        List<String> lines = new ArrayList<>();

        for (long second = 0; second <= 16 * 60; second++) {
            lines.addAll(countdown.due(MORNING_BEFORE.plusSeconds(second)));
        }

        assertEquals(13, lines.size(), "three minute lines and ten second lines, once each: " + lines);
        assertTrue(lines.get(0).contains("15 Minuten"), lines.get(0));
        assertTrue(lines.get(lines.size() - 1).contains("1 Sekunde"), lines.get(lines.size() - 1));
    }

    @Test
    void aSecondCallAtTheSameInstantAnnouncesNothingAgain() {
        RestartCountdown countdown = new RestartCountdown(DAILY, MORNING_BEFORE);
        countdown.due(RESTART.minusSeconds(59));

        assertEquals(List.of(), countdown.due(RESTART.minusSeconds(59)), "the line of a threshold is sent once");
    }

    @Test
    void aProcessThatStartsAtThreeFiftyEightDoesNotReplayPassedThresholds() {
        Instant started = RESTART.minusSeconds(120);
        RestartCountdown countdown = new RestartCountdown(DAILY, started);

        List<String> atStart = countdown.due(started);
        List<String> atOneMinute = countdown.due(RESTART.minusSeconds(60));

        assertEquals(List.of(), atStart, "the fifteen and five minute lines were passed before the start");
        assertEquals(1, atOneMinute.size(), "the one minute line is still due: " + atOneMinute);
        assertTrue(atOneMinute.get(0).contains("1 Minute"), atOneMinute.get(0));
    }

    @Test
    void eachLineIsMixedGermanAndEnglish() {
        RestartCountdown countdown = new RestartCountdown(DAILY, MORNING_BEFORE);

        String line = countdown.due(RESTART.minusSeconds(300)).get(0);

        assertTrue(line.contains("Server-Neustart") && line.contains("Server restart"), line);
    }

    @Test
    void noLineIsDueAfterTheRestartForTheNextRestartIsStillAhead() {
        RestartCountdown countdown = new RestartCountdown(DAILY, MORNING_BEFORE);

        assertEquals(List.of(), countdown.due(RESTART.plusSeconds(30)), "the next restart is a day away");
    }
}
