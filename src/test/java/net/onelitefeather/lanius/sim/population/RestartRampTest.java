package net.onelitefeather.lanius.sim.population;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The restart's effect on the online set: none while down, the ramp after the downtime, the same set on every pod. */
class RestartRampTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 42L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int POOL_SIZE = 600;
    private static final Restart DAILY = new Restart(LocalTime.of(4, 0), BERLIN, SEED);
    private static final LocalDate DATE = LocalDate.of(2026, 12, 10);

    private static OnlineSet set(Restart restart) {
        return new OnlineSet(new FakeIdentityPool(SEED, POOL_SIZE), BERLIN, SEED, MIN, MAX, restart);
    }

    @Test
    void nobodyIsOnlineWhileTheServerIsDown() {
        Instant restart = DAILY.instantOn(DATE);

        assertTrue(set(DAILY).at(restart.plusSeconds(1)).isEmpty(), "the downtime shows an empty online set");
    }

    @Test
    void theCountAfterFiveMinutesOfRampIsCappedAtHalfTheCurve() {
        Instant rampFive = DAILY.instantOn(DATE).plus(DAILY.downtimeOn(DATE)).plusSeconds(300);
        int curve = PopulationCurve.target(rampFive, BERLIN, SEED, MIN, MAX);
        int expected = Math.min(curve, (curve + 1) / 2);

        assertEquals(expected, set(DAILY).at(rampFive).size(), "the ramp admits ceil(target / 2) at five minutes");
    }

    @Test
    void theOnlineSetIsTheCurveAfterTheRampIsOver() {
        Instant later = DAILY.instantOn(DATE).plus(DAILY.downtimeOn(DATE)).plusSeconds(601);

        assertEquals(PopulationCurve.target(later, BERLIN, SEED, MIN, MAX), set(DAILY).at(later).size(),
                "after the ramp the count equals the curve");
    }

    @Test
    void twoPodsWithTheSameSeedAgreeOnTheRampAtTheSameSecond() {
        Instant rampThirty = DAILY.instantOn(DATE).plus(DAILY.downtimeOn(DATE)).plusSeconds(30);

        assertEquals(set(DAILY).at(rampThirty), set(new Restart(LocalTime.of(4, 0), BERLIN, SEED)).at(rampThirty),
                "two pods show the same fake players at the same second");
    }

    @Test
    void aSetWithoutARestartIsUnchanged() {
        Instant restart = DAILY.instantOn(DATE);
        Instant noon = restart.plus(Duration.ofHours(8));

        assertEquals(new OnlineSet(new FakeIdentityPool(SEED, POOL_SIZE), BERLIN, SEED, MIN, MAX).at(noon),
                set(Restart.disabled()).at(noon), "the disabled schedule keeps the merged behaviour");
    }
}
