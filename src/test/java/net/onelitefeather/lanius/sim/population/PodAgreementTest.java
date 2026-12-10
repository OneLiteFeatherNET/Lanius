package net.onelitefeather.lanius.sim.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Two pods with the same configuration agree; each test builds its own pods and clocks, and nothing sleeps. */
class PodAgreementTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 42L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int POOL_SIZE = 600;
    private static final int SAMPLE_SIZE = 12;
    private static final int STEP_SECONDS = 10;
    private static final long TEN_MINUTES = 600;
    /** Share of sessions under ten minutes over one simulated day, per seed (the requirement of the proposal). */
    static final double SHORT_SESSION_BOUND = 0.15;

    @Test
    void podsThatStartedAtDifferentTimesShowTheSameCountAndSampleAtOneSecond() {
        Instant now = LocalDateTime.of(2026, 12, 9, 16, 20, 5).atZone(BERLIN).toInstant();
        Population early = pod(LocalDateTime.of(2026, 12, 9, 3, 0));
        Population late = pod(LocalDateTime.of(2026, 12, 9, 15, 0));

        assertEquals(early.onlineAt(now).size(), late.onlineAt(now).size(), "online counts differ at 16:20:05");
        assertEquals(early.pingSample(now, SAMPLE_SIZE), late.pingSample(now, SAMPLE_SIZE),
                "ping samples differ at 16:20:05");
    }

    @Test
    void sessionsShorterThanTenMinutesStayBelowFifteenPercentOverOneSimulatedDay() {
        for (long seed : new long[] {42L, 7L, 1234L}) {
            double share = shortSessionShare(seed);
            assertTrue(share < SHORT_SESSION_BOUND, "seed " + seed + ": share of sessions under ten minutes is "
                    + share + " (bound " + SHORT_SESSION_BOUND + ")");
        }
    }

    /** The share of sessions under ten minutes that start and end inside one simulated day, sampled every 10 s. */
    private static double shortSessionShare(long seed) {
        OnlineSet set = new OnlineSet(new FakeIdentityPool(seed, POOL_SIZE), BERLIN, seed, MIN, MAX);
        Instant start = LocalDateTime.of(2026, 12, 9, 0, 0).atZone(BERLIN).toInstant();
        long day = Duration.ofDays(1).getSeconds();
        Map<FakeIdentity, Long> joinedAt = new HashMap<>();
        Set<FakeIdentity> previous = new HashSet<>(set.at(start));
        int sessions = 0;
        int shortSessions = 0;

        for (long second = STEP_SECONDS; second <= day; second += STEP_SECONDS) {
            Instant now = start.plusSeconds(second);
            Set<FakeIdentity> current = new HashSet<>(set.at(now));
            for (FakeIdentity identity : previous) {
                if (current.contains(identity)) {
                    continue;
                }
                Long since = joinedAt.remove(identity);
                if (since != null) {
                    sessions++;
                    if (second - since < TEN_MINUTES) {
                        shortSessions++;
                    }
                }
            }
            for (FakeIdentity identity : current) {
                if (!previous.contains(identity)) {
                    joinedAt.put(identity, second);
                }
            }
            previous = current;
        }

        assertTrue(sessions > 0, "seed " + seed + ": the day holds completed sessions");
        return (double) shortSessions / sessions;
    }

    private static Population pod(LocalDateTime start) {
        return new Population(new FakeIdentityPool(SEED, POOL_SIZE),
                new MutableClock(start.atZone(BERLIN).toInstant()), BERLIN, SEED, MIN, MAX);
    }
}
