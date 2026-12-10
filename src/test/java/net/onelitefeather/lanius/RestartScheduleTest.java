package net.onelitefeather.lanius;

import net.onelitefeather.lanius.sim.population.Restart;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The restart as a pure function of the seed, the instant and the zone: no clock, no state, no sleep. */
class RestartScheduleTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 7L;
    private static final LocalDate DECEMBER = LocalDate.of(2026, 12, 10);
    private static final Restart DAILY = new Restart(LocalTime.of(4, 0), BERLIN, SEED);

    @Test
    void defaultRestartInstantIsFourOClockInTheConfiguredZone() {
        Instant expected = ZonedDateTime.of(DECEMBER, LocalTime.of(4, 0), BERLIN).toInstant();

        assertEquals(expected, DAILY.instantOn(DECEMBER), "04:00 in Europe/Berlin on the date");
        assertEquals(Instant.parse("2026-12-10T03:00:00Z"), expected, "in December Berlin is UTC+1");
    }

    @Test
    void theDisabledScheduleHasNoRestart() {
        assertFalse(Restart.disabled().enabled(), "an empty LANIUS_RESTART_AT gives no schedule");
        assertEquals(Restart.State.UP, Restart.disabled().stateAt(DAILY.instantOn(DECEMBER)),
                "the disabled schedule is never down");
    }

    @Test
    void downtimeIsBetweenFortyFiveAndNinetySecondsForEveryDateOfAYear() {
        LocalDate date = LocalDate.of(2026, 1, 1);
        for (int day = 0; day < 365; day++) {
            long seconds = DAILY.downtimeOn(date.plusDays(day)).getSeconds();
            assertTrue(seconds >= 45 && seconds <= 90, "downtime of " + date.plusDays(day) + " was " + seconds + " s");
        }
    }

    @Test
    void downtimeIsEqualForTwoInstancesWithTheSameSeed() {
        Restart other = new Restart(LocalTime.of(4, 0), BERLIN, SEED);

        assertEquals(DAILY.downtimeOn(DECEMBER), other.downtimeOn(DECEMBER), "two pods agree on the downtime");
    }

    @Test
    void stateIsDownFromTheRestartUntilTheDowntimeEnds() {
        Instant restart = DAILY.instantOn(DECEMBER);
        Duration downtime = DAILY.downtimeOn(DECEMBER);

        assertEquals(Restart.State.DOWN, DAILY.stateAt(restart), "down at the restart instant");
        assertEquals(Restart.State.DOWN, DAILY.stateAt(restart.plus(downtime).minusSeconds(1)), "down until the last second");
        assertEquals(Restart.State.RAMP, DAILY.stateAt(restart.plus(downtime)), "ramp when the downtime is over");
    }

    @Test
    void rampLastsTenMinutesAndThenTheStateIsUp() {
        Instant restart = DAILY.instantOn(DECEMBER);
        Duration downtime = DAILY.downtimeOn(DECEMBER);

        assertEquals(Restart.State.RAMP, DAILY.stateAt(restart.plus(downtime).plusSeconds(599)), "ramp before 600 s");
        assertEquals(Restart.State.UP, DAILY.stateAt(restart.plus(downtime).plusSeconds(600)), "up after 600 s");
    }

    @Test
    void rampCapIsTheCeilingOfTheTargetAndTheElapsedFraction() {
        Instant restart = DAILY.instantOn(DECEMBER);
        Instant rampStart = restart.plus(DAILY.downtimeOn(DECEMBER));

        assertEquals(20, DAILY.cap(rampStart.plusSeconds(300), 40), "half of the ramp allows half of the target");
        assertEquals(1, DAILY.cap(rampStart.plusSeconds(1), 40), "the ceiling admits one seat at once");
        assertEquals(0, DAILY.cap(rampStart, 40), "nothing at the first instant of the ramp");
        assertEquals(40, DAILY.cap(rampStart.plusSeconds(600), 40), "the full target after the ramp");
    }

    @Test
    void capIsZeroDuringTheDowntimeAndTheTargetOtherwise() {
        Instant restart = DAILY.instantOn(DECEMBER);

        assertEquals(0, DAILY.cap(restart.plusSeconds(1), 40), "no fake player while the server is down");
        assertEquals(40, DAILY.cap(restart.minusSeconds(3_600), 40), "the target before the restart");
        assertEquals(40, Restart.disabled().cap(restart.plusSeconds(1), 40), "a disabled schedule caps nothing");
    }

    @Test
    void restartAtFiveToMidnightIsFoundAcrossMidnight() {
        Restart late = new Restart(LocalTime.of(23, 59), BERLIN, SEED);
        Instant restartOnTheEvening = late.instantOn(DECEMBER);

        assertEquals(Restart.State.DOWN, late.stateAt(restartOnTheEvening.plusSeconds(1)),
                "the restart of the previous date is still in its downtime after midnight");
    }

    @Test
    void springDaylightSavingDayRestartAtTwoThirtyMovesForwardAsZonedDateTimeDoes() {
        // 2026-03-29 02:00 to 03:00 does not exist in Berlin: 02:30 becomes 03:30 CEST, which is 01:30 UTC.
        Restart inGap = new Restart(LocalTime.of(2, 30), BERLIN, SEED);

        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), inGap.instantOn(LocalDate.of(2026, 3, 29)));
    }

    @Test
    void theDefaultRestartIsNotAffectedByTheSpringGap() {
        assertEquals(Instant.parse("2026-03-29T02:00:00Z"), DAILY.instantOn(LocalDate.of(2026, 3, 29)),
                "04:00 CEST on the spring day is two o'clock UTC");
    }
}
