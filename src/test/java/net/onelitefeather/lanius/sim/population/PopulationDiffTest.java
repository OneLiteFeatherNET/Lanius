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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PopulationDiffTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final long SEED = 42L;
    private static final int MIN = 20;
    private static final int MAX = 100;
    private static final int POOL_SIZE = 180;

    private static Population population(MutableClock clock) {
        return new Population(new FakeIdentityPool(SEED, POOL_SIZE), clock, BERLIN, SEED, MIN, MAX);
    }

    private static MutableClock clockAt(LocalDateTime local) {
        return new MutableClock(local.atZone(BERLIN).toInstant());
    }

    private static List<FakeIdentity> identities(List<Population.OnlineFake> online) {
        return online.stream().map(Population.OnlineFake::identity).toList();
    }

    /** The changes a pod must announce between two sets: leaves in the order of the old set, then joins. */
    private static List<Population.Change> expectedChanges(List<FakeIdentity> before, List<FakeIdentity> after) {
        Set<FakeIdentity> kept = new HashSet<>(after);
        Set<FakeIdentity> previous = new HashSet<>(before);
        List<Population.Change> changes = new ArrayList<>();
        for (FakeIdentity identity : before) {
            if (!kept.contains(identity)) {
                changes.add(new Population.Change(identity, false));
            }
        }
        for (FakeIdentity identity : after) {
            if (!previous.contains(identity)) {
                changes.add(new Population.Change(identity, true));
            }
        }
        return changes;
    }

    @Test
    void changesOfEachSecondAreTheDifferenceOfTheSetsWithLeavesFirst() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 16, 0));
        Population population = population(clock);
        population.step();
        List<FakeIdentity> previous = identities(population.online());

        for (int second = 0; second < 3600; second++) {
            clock.advance(Duration.ofSeconds(1));
            List<Population.Change> changes = population.step();
            List<FakeIdentity> current = identities(population.online());
            assertEquals(expectedChanges(previous, current), changes, "changes at second " + second);
            previous = current;
        }
    }

    @Test
    void aNewPodAnnouncesNothingAtItsFirstStep() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 15, 0));
        Population population = population(clock);

        assertTrue(population.step().isEmpty(), "the initial set of a new pod is not announced");
    }

    @Test
    void podStartedAtThreeAmAndPodStartedAtFifteenHundredAnnounceTheSameChangesAfterwards() {
        Instant start = LocalDateTime.of(2026, 12, 9, 15, 0).atZone(BERLIN).toInstant();
        MutableClock earlyClock = new MutableClock(LocalDateTime.of(2026, 12, 9, 3, 0).atZone(BERLIN).toInstant());
        Population early = population(earlyClock);
        earlyClock.advance(Duration.between(earlyClock.instant(), start));
        MutableClock lateClock = new MutableClock(start);
        Population late = population(lateClock);

        assertEquals(early.step(), late.step(), "both pods start at 15:00 without changes");
        for (int second = 1; second <= 1800; second++) {
            earlyClock.advance(Duration.ofSeconds(1));
            lateClock.advance(Duration.ofSeconds(1));
            assertEquals(late.step(), early.step(), "changes at " + second + " seconds after 15:00");
        }
    }

    @Test
    void theNumberOfStepsDoesNotChangeTheSet() {
        Instant evening = LocalDateTime.of(2026, 12, 9, 21, 0).atZone(BERLIN).toInstant();
        MutableClock busyClock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population busy = population(busyClock);
        for (int second = 0; second < 3600; second++) {
            busy.step();
            busyClock.advance(Duration.ofSeconds(1));
        }
        MutableClock idleClock = new MutableClock(evening);
        Population idle = population(idleClock);
        idle.step();

        assertEquals(identities(idle.onlineAt(evening)), identities(busy.onlineAt(evening)),
                "a pod that stepped an hour and a pod that stepped once disagree at 21:00");
    }

    @Test
    void staffIsTheSameOnTwoPodsAtOneInstant() {
        Instant now = LocalDateTime.of(2026, 12, 9, 21, 30).atZone(BERLIN).toInstant();
        Population early = population(new MutableClock(LocalDateTime.of(2026, 12, 9, 3, 0).atZone(BERLIN).toInstant()));
        Population late = population(new MutableClock(LocalDateTime.of(2026, 12, 9, 15, 0).atZone(BERLIN).toInstant()));

        assertEquals(staffOf(early.onlineAt(now)), staffOf(late.onlineAt(now)),
                "two pods with the same seed disagree on the staff at 21:30");
    }

    @Test
    void aModOrAdminIsOnlyOnlineFromTenOnwardsEveryDay() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 0, 0));
        Population population = population(clock);

        for (int minute = 0; minute < 24 * 60; minute++) {
            boolean staffOnline = population.onlineAt(clock.instant()).stream()
                    .anyMatch(fake -> isModOrAdmin(fake.identity()));
            int hour = ZonedDateTime.ofInstant(clock.instant(), BERLIN).getHour();
            if (hour >= 10) {
                assertTrue(staffOnline, "no MOD or ADMIN online at " + hour + ":" + minute % 60);
            } else {
                assertFalse(staffOnline, "a MOD or ADMIN is online before 10:00 at " + hour + ":" + minute % 60);
            }
            clock.advance(Duration.ofMinutes(1));
        }
    }

    @Test
    void theOwnerIsOnlyOnlineBetweenSevenAndElevenOnSomeEvenings() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 0, 0));
        Population population = population(clock);
        boolean ownerSeen = false;

        for (int minute = 0; minute < 2 * 24 * 60; minute++) {
            int hour = ZonedDateTime.ofInstant(clock.instant(), BERLIN).getHour();
            boolean owner = population.onlineAt(clock.instant()).stream()
                    .anyMatch(fake -> fake.identity().rank() == Rank.OWNER);
            if (owner) {
                ownerSeen = true;
                assertTrue(hour >= 19 && hour < 23, "owner online at " + hour + ":" + minute % 60);
            }
            clock.advance(Duration.ofMinutes(1));
        }

        assertTrue(ownerSeen, "the owner is online on some evening of two days");
    }

    @Test
    void sameSeedGivesTheSameChangesOfAnHour() {
        assertEquals(changesOfAnHour(), changesOfAnHour());
    }

    private static List<String> changesOfAnHour() {
        MutableClock clock = clockAt(LocalDateTime.of(2026, 12, 9, 20, 0));
        Population population = population(clock);
        List<String> changes = new ArrayList<>();

        for (int second = 0; second < 3600; second++) {
            for (Population.Change change : population.step()) {
                changes.add((change.joined() ? "+" : "-") + change.who().name());
            }
            clock.advance(Duration.ofSeconds(1));
        }
        return changes;
    }

    private static Set<FakeIdentity> staffOf(List<Population.OnlineFake> online) {
        Set<FakeIdentity> staff = new HashSet<>();
        for (Population.OnlineFake fake : online) {
            if (fake.identity().rank().staff()) {
                staff.add(fake.identity());
            }
        }
        return staff;
    }

    private static boolean isModOrAdmin(FakeIdentity identity) {
        return identity.rank() == Rank.MOD || identity.rank() == Rank.ADMIN;
    }
}
