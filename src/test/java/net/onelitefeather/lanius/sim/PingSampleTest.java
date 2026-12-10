package net.onelitefeather.lanius.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.minestom.server.ping.Status;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import org.junit.jupiter.api.Test;

/**
 * The player sample of a status answer is a function of the clock at the ping. Each test builds its own simulation on
 * a fresh process and moves its own clock; nothing sleeps.
 */
@EnvTest
class PingSampleTest {

    private static final Simulation.Settings SETTINGS = new Simulation.Settings("Lanius", "motd", 100, 30, 30,
            ZoneId.of("UTC"), 7L, 1234);
    private static final Instant START = Instant.parse("2026-12-05T20:00:00Z");

    @Test
    void twoStatusRequestsAtOneInstantGiveTheSameSample(Env env) {
        ManualClock clock = new ManualClock(START);
        Simulation simulation = Simulation.start(env.process(), SETTINGS, clock, () -> 0, (kind, visitor) -> { });

        Status first = simulation.status(0);
        Status second = simulation.status(0);

        assertEquals(names(first), names(second), "two pings at one instant show different samples");
    }

    @Test
    void requestsInDifferentFiveSecondBucketsGiveDifferentSamples(Env env) {
        ManualClock clock = new ManualClock(START);
        Simulation simulation = Simulation.start(env.process(), SETTINGS, clock, () -> 0, (kind, visitor) -> { });

        Status first = simulation.status(0);
        clock.advance(Duration.ofSeconds(5));
        Status second = simulation.status(0);

        assertNotEquals(names(first), names(second), "pings in two buckets show the same sample");
    }

    @Test
    void sampleHasAtMostTwelveNamesFromTheOnlineSetAndTheCountAddsTheAdmittedPlayers(Env env) {
        ManualClock clock = new ManualClock(START);
        Simulation simulation = Simulation.start(env.process(), SETTINGS, clock, () -> 0, (kind, visitor) -> { });
        List<String> online = simulation.fakeNames();

        Status status = simulation.status(3);

        assertEquals(online.size() + 3, status.playerInfo().onlinePlayers(), "online count is fake plus admitted");
        assertTrue(status.playerInfo().sample().size() <= 12, "the sample holds at most twelve names");
        assertEquals(12, status.playerInfo().sample().size(), "the sample is full with 30 fake players online");
        for (String name : names(status)) {
            assertTrue(online.contains(name), name + " is in the sample but not online");
        }
    }

    private static List<String> names(Status status) {
        return status.playerInfo().sample().stream()
                .map(entry -> PlainTextComponentSerializer.plainText().serialize(entry.getName()))
                .toList();
    }

    /** A clock the test moves by hand. */
    private static final class ManualClock extends Clock {
        private Instant now;

        ManualClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
