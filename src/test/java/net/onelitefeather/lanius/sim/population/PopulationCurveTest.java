package net.onelitefeather.lanius.sim.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class PopulationCurveTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 7L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int SLOTS_PER_DAY = 24 * 4;
    private static final int SLOTS_PER_WEEK = 7 * SLOTS_PER_DAY;

    private static int target(LocalDateTime local) {
        return PopulationCurve.target(berlin(local), BERLIN, SEED, MIN, MAX);
    }

    private static Instant berlin(LocalDateTime local) {
        return local.atZone(BERLIN).toInstant();
    }

    @Test
    void targetAtTheNightMinimumIsWithinAFewPlayersOfTheMinimum() {
        int target = target(LocalDateTime.of(2026, 12, 8, 5, 30));

        assertTrue(target <= MIN + 5, "05:30 on a Tuesday gave " + target);
    }

    @Test
    void targetAtTheEveningMaximumIsWithinAFewPlayersOfTheMaximum() {
        int target = target(LocalDateTime.of(2026, 12, 9, 20, 30));

        assertTrue(target >= MAX - 5, "20:30 on a Wednesday gave " + target);
    }

    @Test
    void everySlotOfAWeekLiesWithinTheBounds() {
        LocalDateTime monday = LocalDateTime.of(2026, 12, 7, 0, 0);

        for (int slot = 0; slot < SLOTS_PER_WEEK; slot++) {
            int target = target(monday.plusMinutes(15L * slot));
            assertTrue(target >= MIN && target <= MAX, "slot " + slot + " gave " + target);
        }
    }

    @Test
    void targetIsContinuousAcrossEverySlotBoundaryOfAWeek() {
        LocalDateTime monday = LocalDateTime.of(2026, 12, 7, 0, 0);

        for (int slot = 1; slot < SLOTS_PER_WEEK; slot++) {
            Instant boundary = berlin(monday.plusMinutes(15L * slot));
            int before = PopulationCurve.target(boundary.minusSeconds(1), BERLIN, SEED, MIN, MAX);
            int after = PopulationCurve.target(boundary.plusSeconds(1), BERLIN, SEED, MIN, MAX);
            assertTrue(Math.abs(after - before) <= 1,
                    "slot boundary " + slot + " jumps from " + before + " to " + after);
        }
    }

    @Test
    void targetIsClampedToNarrowBounds() {
        LocalDateTime monday = LocalDateTime.of(2026, 12, 7, 0, 0);

        for (int slot = 0; slot < SLOTS_PER_WEEK; slot++) {
            Instant instant = berlin(monday.plusMinutes(15L * slot));
            int target = PopulationCurve.target(instant, BERLIN, SEED, 3, 9);
            assertTrue(target >= 3 && target <= 9, "slot " + slot + " gave " + target);
        }
    }

    @Test
    void saturdayIsAtMostFifteenPercentAboveWednesdayAtTheSameTime() {
        LocalDateTime wednesday = LocalDateTime.of(2026, 12, 9, 0, 0);
        LocalDateTime saturday = LocalDateTime.of(2026, 12, 12, 0, 0);

        for (int slot = 0; slot < SLOTS_PER_DAY; slot++) {
            int wed = target(wednesday.plusMinutes(15L * slot));
            int sat = target(saturday.plusMinutes(15L * slot));
            // Rounding of both values may add up to two players.
            assertTrue(sat <= wed * 1.15 + 2, "slot " + slot + ": wednesday " + wed + ", saturday " + sat);
        }
    }

    @Test
    void weekendUpliftRaisesTheMiddayTargetAboveTheWednesday() {
        int wednesday = target(LocalDateTime.of(2026, 12, 9, 12, 0));
        int saturday = target(LocalDateTime.of(2026, 12, 12, 12, 0));

        assertTrue(saturday > wednesday, "wednesday " + wednesday + ", saturday " + saturday);
    }

    @Test
    void sameInstantGivesTheSameTargetInEitherOrder() {
        Instant evening = berlin(LocalDateTime.of(2026, 12, 9, 18, 15));
        Instant night = berlin(LocalDateTime.of(2026, 12, 12, 3, 45));

        int firstEvening = PopulationCurve.target(evening, BERLIN, SEED, MIN, MAX);
        int firstNight = PopulationCurve.target(night, BERLIN, SEED, MIN, MAX);
        int secondNight = PopulationCurve.target(night, BERLIN, SEED, MIN, MAX);
        int secondEvening = PopulationCurve.target(evening, BERLIN, SEED, MIN, MAX);

        assertEquals(firstEvening, secondEvening);
        assertEquals(firstNight, secondNight);
    }

    @Test
    void targetFollowsTheLocalHourAcrossDaylightSavingTime() {
        // Both are Mondays at 17:00 on the wall clock: one in CET (UTC+1), one in CEST (UTC+2).
        int winter = target(LocalDateTime.of(2026, 12, 7, 17, 0));
        int summer = target(LocalDateTime.of(2026, 6, 15, 17, 0));

        assertEquals(winter, summer);
    }
}
