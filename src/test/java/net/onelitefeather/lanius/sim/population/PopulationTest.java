package net.onelitefeather.lanius.sim.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PopulationTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 42L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int POOL_SIZE = 300;
    private static final int SECONDS_PER_HOUR = 3600;

    private static Population population(MutableClock clock, long seed) {
        return new Population(new FakeIdentityPool(seed, POOL_SIZE), clock, BERLIN, seed, MIN, MAX,
                new Random(seed));
    }

    private static MutableClock clockAt(LocalDateTime local) {
        return new MutableClock(local.atZone(BERLIN).toInstant());
    }

    private static int secondOfDay(MutableClock clock) {
        return ZonedDateTime.ofInstant(clock.instant(), BERLIN).toLocalTime().toSecondOfDay();
    }

    private static Map<String, Population.OnlineFake> byLowerName(List<Population.OnlineFake> online) {
        Map<String, Population.OnlineFake> map = new HashMap<>();
        for (Population.OnlineFake fake : online) {
            map.put(fake.identity().name().toLowerCase(Locale.ROOT), fake);
        }
        return map;
    }

    @Test
    void atMostOneChangeIsReturnedPerStep() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, SEED);

        for (int second = 0; second < SECONDS_PER_HOUR; second++) {
            assertTrue(population.step().size() <= 1, "more than one change at second " + second);
            clock.advance(Duration.ofSeconds(1));
        }
    }

    @Test
    void twoChangesAreAtLeastFiveSecondsApart() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, SEED);
        Instant previous = null;
        int changes = 0;

        for (int second = 0; second < SECONDS_PER_HOUR; second++) {
            Instant now = clock.instant();
            if (!population.step().isEmpty()) {
                changes++;
                if (previous != null) {
                    long gap = Duration.between(previous, now).toSeconds();
                    assertTrue(gap >= 5, "changes " + gap + " seconds apart");
                }
                previous = now;
            }
            clock.advance(Duration.ofSeconds(1));
        }

        assertTrue(changes > 1, "the scenario must contain several changes");
    }

    @Test
    void atMostTwelveChangesFallInAnySixtySeconds() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 15, 0));
        Population population = population(clock, SEED);
        List<Instant> changeTimes = new ArrayList<>();

        for (int second = 0; second < SECONDS_PER_HOUR; second++) {
            if (!population.step().isEmpty()) {
                changeTimes.add(clock.instant());
            }
            clock.advance(Duration.ofSeconds(1));
        }

        for (Instant start : changeTimes) {
            Instant end = start.plusSeconds(60);
            long inWindow = changeTimes.stream()
                    .filter(time -> !time.isBefore(start) && time.isBefore(end))
                    .count();
            assertTrue(inWindow <= 12, "changes in the minute from " + start + ": " + inWindow);
        }
    }

    @Test
    void theCountConvergesTowardTheTargetInTheEvening() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, SEED);

        for (int second = 0; second < SECONDS_PER_HOUR; second++) {
            population.step();
            clock.advance(Duration.ofSeconds(1));
        }

        int target = PopulationCurve.target(clock.instant(), BERLIN, SEED, MIN, MAX);
        int difference = Math.abs(population.count() - target);
        assertTrue(difference <= 3, "count " + population.count() + " differs from target " + target);
    }

    @Test
    void aModOrAdminIsOnlineFromTenToMidnight() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 9, 50));
        Population population = population(clock, SEED);
        int tenPastTen = 10 * SECONDS_PER_HOUR + 10;

        for (int second = 0; second < 14 * SECONDS_PER_HOUR + 10 * 60; second++) {
            population.step();
            if (secondOfDay(clock) >= tenPastTen) {
                boolean staffOnline = population.online().stream()
                        .anyMatch(fake -> fake.identity().rank() == Rank.MOD
                                || fake.identity().rank() == Rank.ADMIN);
                assertTrue(staffOnline, "no MOD or ADMIN online at second of day " + secondOfDay(clock));
            }
            clock.advance(Duration.ofSeconds(1));
        }
    }

    @Test
    void theOwnerIsOnlyOnlineInTheEvening() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 0, 0));
        Population population = population(clock, SEED);
        int sevenPm = 19 * SECONDS_PER_HOUR;
        int elevenPastEleven = 23 * SECONDS_PER_HOUR + 10;

        for (int second = 0; second < 24 * SECONDS_PER_HOUR; second++) {
            population.step();
            int sod = secondOfDay(clock);
            boolean owner = population.online().stream()
                    .anyMatch(fake -> fake.identity().rank() == Rank.OWNER);
            if (owner) {
                assertTrue(sod >= sevenPm && sod <= elevenPastEleven, "owner online at second of day " + sod);
            }
            clock.advance(Duration.ofSeconds(1));
        }
    }

    @Test
    void aLeaveOnlyTakesAPlayerWhoseSessionHasEnded() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, SEED);
        int leaves = 0;

        for (int second = 0; second < 6 * SECONDS_PER_HOUR; second++) {
            Instant now = clock.instant();
            Map<String, Population.OnlineFake> before = byLowerName(population.online());
            for (Population.Change change : population.step()) {
                if (!change.joined()) {
                    leaves++;
                    Population.OnlineFake leaving = before.get(change.who().name().toLowerCase(Locale.ROOT));
                    assertTrue(leaving != null, "leaving player was not online: " + change.who().name());
                    assertFalse(leaving.endsAt().isAfter(now),
                            "left before the session ended: " + change.who().name());
                }
            }
            clock.advance(Duration.ofSeconds(1));
        }

        assertTrue(leaves > 0, "the scenario must contain leaves");
    }

    @Test
    void sameSeedGivesTheSameChanges() {
        List<String> first = changesOfAnHour(SEED);
        List<String> second = changesOfAnHour(SEED);

        assertEquals(first, second);
    }

    @Test
    void regularsOfTheEveningReturnOnTheNextDay() {
        Instant dayOneEvening = LocalDateTime.of(2026, 12, 8, 21, 0).atZone(BERLIN).toInstant();
        Instant dayTwoEvening = LocalDateTime.of(2026, 12, 9, 21, 0).atZone(BERLIN).toInstant();
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 8, 0, 0));
        Population population = population(clock, SEED);
        Set<String> dayOne = new HashSet<>();
        Set<String> dayTwo = new HashSet<>();

        while (!clock.instant().isAfter(dayTwoEvening)) {
            population.step();
            Instant now = clock.instant();
            if (now.equals(dayOneEvening)) {
                population.online().forEach(fake -> dayOne.add(fake.identity().name()));
            } else if (now.equals(dayTwoEvening)) {
                population.online().forEach(fake -> dayTwo.add(fake.identity().name()));
            }
            clock.advance(Duration.ofSeconds(1));
        }

        Set<String> shared = new HashSet<>(dayOne);
        shared.retainAll(dayTwo);
        assertTrue(!shared.isEmpty(),
                "no name of the evening of day one is online on day two: " + dayOne.size() + " and " + dayTwo.size());
    }

    @Test
    void latencyStaysWithinTheBelievableRange() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, SEED);

        for (int second = 0; second < 10 * 60; second++) {
            population.step();
            for (Population.OnlineFake fake : population.online()) {
                assertTrue(fake.latencyMs() >= 15 && fake.latencyMs() <= 180,
                        "latency " + fake.latencyMs() + " for " + fake.identity().name());
            }
            clock.advance(Duration.ofSeconds(1));
        }
    }

    private static List<String> changesOfAnHour(long seed) {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, seed);
        List<String> changes = new ArrayList<>();

        for (int second = 0; second < SECONDS_PER_HOUR; second++) {
            for (Population.Change change : population.step()) {
                changes.add((change.joined() ? "+" : "-") + change.who().name());
            }
            clock.advance(Duration.ofSeconds(1));
        }
        return changes;
    }
}
