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
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class OnlineSetTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 42L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int POOL_SIZE = 600;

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
    void holderOfASeatChangesOnlyAtTheBoundaryOfItsBlock() {
        OnlineSet set = set(SEED);
        int seat = 3;
        long length = set.blockSeconds(seat);
        long phase = set.phaseSeconds(seat);
        Instant start = berlin(LocalDateTime.of(2026, 12, 9, 0, 0));
        FakeIdentity holder = set.holderOf(seat, start);
        List<Instant> changes = new ArrayList<>();

        for (long second = 1; second <= 2 * 24 * 3600; second++) {
            Instant now = start.plusSeconds(second);
            if (!set.holderOf(seat, now).equals(holder)) {
                changes.add(now);
                holder = set.holderOf(seat, now);
            }
        }

        assertTrue(changes.size() >= 2, "two days hold several blocks of at most 160 minutes");
        for (Instant change : changes) {
            assertEquals(0, Math.floorMod(change.getEpochSecond() + phase, length),
                    "holder of seat " + seat + " changed off its block boundary at " + change);
        }
    }

    @Test
    void blockLengthOfEverySeatIsBetweenFortyAndOneHundredSixtyMinutes() {
        OnlineSet set = set(SEED);

        for (int seat = 0; seat < set.seats(); seat++) {
            long minutes = set.blockSeconds(seat) / 60;
            assertTrue(minutes >= 40 && minutes <= 160, "seat " + seat + " has blocks of " + minutes + " minutes");
        }
    }

    @Test
    void seatsWithTheSameBlockLengthHaveDifferentPhases() {
        OnlineSet set = set(SEED);
        Map<Long, List<Long>> phasesByLength = new TreeMap<>();
        for (int seat = 0; seat < set.seats(); seat++) {
            phasesByLength.computeIfAbsent(set.blockSeconds(seat), key -> new ArrayList<>())
                    .add(set.phaseSeconds(seat));
        }

        int groupsWithTwo = 0;
        for (Map.Entry<Long, List<Long>> group : phasesByLength.entrySet()) {
            if (group.getValue().size() < 2) {
                continue;
            }
            groupsWithTwo++;
            assertTrue(new HashSet<>(group.getValue()).size() > 1,
                    "all seats with blocks of " + group.getKey() + " seconds start at the same phase");
        }
        assertTrue(groupsWithTwo > 0, "the seats include two with the same block length");
    }

    @Test
    void nameGroupsOfTheSeatsAreDisjointAndCoverTheRegularPool() {
        OnlineSet set = set(SEED);
        Set<FakeIdentity> seen = new HashSet<>();
        int total = 0;

        for (int seat = 0; seat < set.seats(); seat++) {
            assertTrue(!set.groupOf(seat).isEmpty(), "seat " + seat + " has no name");
            total += set.groupOf(seat).size();
            seen.addAll(set.groupOf(seat));
        }

        assertEquals(total, seen.size(), "a name belongs to two seats");
        assertEquals(new HashSet<>(regulars(SEED)), seen, "the groups do not cover the regular pool");
    }
}
