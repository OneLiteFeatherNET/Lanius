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
        return new Population(new FakeIdentityPool(seed, POOL_SIZE), clock, BERLIN, seed, MIN, MAX);
    }

    private static MutableClock clockAt(LocalDateTime local) {
        return new MutableClock(local.atZone(BERLIN).toInstant());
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
    void theCountEqualsTheCurveTargetAtEverySecondOfAnEvening() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock, SEED);

        for (int second = 0; second < SECONDS_PER_HOUR; second++) {
            population.step();
            int target = PopulationCurve.target(clock.instant(), BERLIN, SEED, MIN, MAX);
            assertEquals(target, population.count(), "count at second " + second + " of the evening");
            clock.advance(Duration.ofSeconds(1));
        }
    }

    @Test
    void regularsOfTheEveningReturnOnTheNextDay() {
        Instant dayOneEvening = LocalDateTime.of(2026, 12, 8, 21, 0).atZone(BERLIN).toInstant();
        Instant dayTwoEvening = LocalDateTime.of(2026, 12, 9, 21, 0).atZone(BERLIN).toInstant();
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 8, 0, 0));
        Population population = population(clock, SEED);
        Set<String> dayOne = new HashSet<>();
        Set<String> dayTwo = new HashSet<>();

        dayOne.addAll(names(population.onlineAt(dayOneEvening)));
        dayTwo.addAll(names(population.onlineAt(dayTwoEvening)));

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
            for (Population.OnlineFake fake : population.online()) {
                assertTrue(fake.latencyMs() >= 15 && fake.latencyMs() <= 180,
                        "latency " + fake.latencyMs() + " for " + fake.identity().name());
            }
            clock.advance(Duration.ofSeconds(1));
        }
    }

    private static List<String> names(List<Population.OnlineFake> online) {
        return online.stream().map(fake -> fake.identity().name()).toList();
    }
}
