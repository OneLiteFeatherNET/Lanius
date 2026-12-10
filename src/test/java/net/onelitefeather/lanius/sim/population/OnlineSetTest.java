package net.onelitefeather.lanius.sim.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class OnlineSetTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 42L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int POOL_SIZE = 180;
    private static final long MINUTE_SECONDS = 60;

    private static OnlineSet set(long seed) {
        return new OnlineSet(new FakeIdentityPool(seed, POOL_SIZE), BERLIN, seed, MIN, MAX);
    }

    private static Instant berlin(LocalDateTime local) {
        return local.atZone(BERLIN).toInstant();
    }

    private static List<FakeIdentity> regulars(long seed) {
        return new FakeIdentityPool(seed, POOL_SIZE).all().stream()
                .filter(identity -> identity.rank() != Rank.OWNER
                        && identity.rank() != Rank.ADMIN
                        && identity.rank() != Rank.MOD)
                .toList();
    }

    @Test
    void twoSetsWithTheSameSeedAgreeAtOneInstantWhateverTheyEvaluatedBefore() {
        Instant instant = berlin(LocalDateTime.of(2026, 12, 9, 16, 20));
        OnlineSet early = set(SEED);
        early.at(berlin(LocalDateTime.of(2026, 12, 9, 3, 0)));
        early.at(berlin(LocalDateTime.of(2026, 12, 9, 9, 0)));
        OnlineSet late = set(SEED);

        assertEquals(late.at(instant), early.at(instant), "two sets with the same seed differ at 16:20:00");
    }

    @Test
    void setSizeEqualsCurveTargetAtEveryMinuteOfTwoDays() {
        OnlineSet set = set(SEED);
        Instant start = berlin(LocalDateTime.of(2026, 12, 8, 0, 0));

        for (int minute = 0; minute < 2 * 24 * 60; minute++) {
            Instant now = start.plus(Duration.ofMinutes(minute));
            int target = PopulationCurve.target(now, BERLIN, SEED, MIN, MAX);
            assertEquals(target, set.at(now).size(), "set size at minute " + minute + " of two days");
        }
    }

    @Test
    void noIdentityIsOnlineTwiceAtOneInstant() {
        OnlineSet set = set(SEED);
        Instant start = berlin(LocalDateTime.of(2026, 12, 9, 0, 0));

        for (int hour = 0; hour < 24; hour++) {
            List<FakeIdentity> members = set.at(start.plus(Duration.ofHours(hour)));
            assertEquals(members.size(), new HashSet<>(members).size(), "duplicate member at hour " + hour);
        }
    }

    @Test
    void rotationWindowChangesOnlyAtItsOwnBoundary() {
        OnlineSet set = set(SEED);
        FakeIdentity identity = regulars(SEED).get(0);
        Instant start = berlin(LocalDateTime.of(2026, 12, 9, 0, 0));
        long length = set.windowLengthSeconds(identity);
        long phase = set.windowPhaseSeconds(identity);
        List<Instant> changes = new ArrayList<>();
        long index = set.windowIndex(identity, start);

        for (long second = 1; second <= 6 * 3600; second++) {
            Instant now = start.plusSeconds(second);
            long current = set.windowIndex(identity, now);
            if (current != index) {
                changes.add(now);
                index = current;
            }
        }

        assertTrue(changes.size() >= 2, "six hours hold at least two windows of at most 170 minutes");
        for (Instant change : changes) {
            assertEquals(0, Math.floorMod(change.getEpochSecond() + phase, length),
                    "window of " + identity.name() + " changed off its boundary at " + change);
        }
        for (int i = 1; i < changes.size(); i++) {
            assertEquals(length, Duration.between(changes.get(i - 1), changes.get(i)).getSeconds(),
                    "consecutive windows of " + identity.name() + " differ in length");
        }
    }

    @Test
    void windowLengthsStayBetweenTenAndOneHundredSeventyMinutes() {
        OnlineSet set = set(SEED);

        for (FakeIdentity identity : regulars(SEED)) {
            long minutes = set.windowLengthSeconds(identity) / MINUTE_SECONDS;
            assertTrue(minutes >= 10 && minutes <= 170, identity.name() + " has a window of " + minutes + " minutes");
        }
    }

    @Test
    void identitiesWithTheSameWindowLengthHaveDifferentPhases() {
        OnlineSet set = set(SEED);
        Map<Long, List<Long>> phasesByLength = new TreeMap<>();
        for (FakeIdentity identity : regulars(SEED)) {
            phasesByLength.computeIfAbsent(set.windowLengthSeconds(identity), key -> new ArrayList<>())
                    .add(set.windowPhaseSeconds(identity));
        }

        int groupsWithTwo = 0;
        for (Map.Entry<Long, List<Long>> group : phasesByLength.entrySet()) {
            if (group.getValue().size() < 2) {
                continue;
            }
            groupsWithTwo++;
            assertTrue(new HashSet<>(group.getValue()).size() > 1,
                    "all identities with a window of " + group.getKey() + " seconds start at the same phase");
        }
        assertTrue(groupsWithTwo > 0, "the pool has identities that share a window length");
    }
}
