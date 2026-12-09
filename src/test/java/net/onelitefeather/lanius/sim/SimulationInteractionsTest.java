package net.onelitefeather.lanius.sim;

import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.event.player.PlayerDisconnectEvent;
import net.minestom.server.network.player.GameProfile;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import net.minestom.testing.TestConnection;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The simulation reports its interactions to a recording sink. Each test builds its own simulation on a fresh Minestom
 * process and moves a clock it owns; the ticks are driven explicitly, and nothing sleeps.
 */
@EnvTest
class SimulationInteractionsTest {

    private static final Pos SPAWN = new Pos(0, 64, 0);
    private static final Simulation.Settings SETTINGS = new Simulation.Settings("Lanius", "motd", 100, 30, 30,
            ZoneId.of("UTC"), 7L, 1234);

    @Test
    void mentionOfAnOnlineFakePlayerIsReportedOnce(Env env) {
        Fixture fixture = new Fixture(env);
        Player visitor = fixture.join("Visitor_01");
        String fake = fixture.simulation.fakeNames().get(0);

        fixture.simulation.onVisitorChat(visitor, "hey " + fake + " wo ist spawn");

        assertEquals(1, fixture.count(Interaction.MENTION), "one line naming a fake player is one mention");
    }

    @Test
    void lineWithoutAFakeNameIsNotReported(Env env) {
        Fixture fixture = new Fixture(env);
        Player visitor = fixture.join("Visitor_02");

        fixture.simulation.onVisitorChat(visitor, "hat wer diamanten?");

        assertEquals(0, fixture.count(Interaction.MENTION), "a line without a fake name is no mention");
    }

    @Test
    void mentionIsReportedWhenTheRateLimitSilencesTheReply(Env env) {
        Fixture fixture = new Fixture(env);
        Player visitor = fixture.join("Visitor_03");
        String fake = fixture.simulation.fakeNames().get(0);
        fixture.simulation.onVisitorChat(visitor, "hi " + fake);
        int before = fixture.count(Interaction.MENTION);

        fixture.simulation.onVisitorChat(visitor, "hello " + fake);
        fixture.run(30);

        assertEquals(before + 1, fixture.count(Interaction.MENTION), "the silenced line is still one mention");
        assertEquals(1, fixture.count(Interaction.REPLY), "only the first line gets a reply");
    }

    @Test
    void whisperToAnOnlineFakePlayerIsReportedOnce(Env env) {
        Fixture fixture = new Fixture(env);
        fixture.join("Visitor_04");
        String fake = fixture.simulation.fakeNames().get(0);

        env.process().command().execute(fixture.last, "msg " + fake + " hi");

        assertEquals(1, fixture.count(Interaction.WHISPER), "a whisper to an online fake player is one whisper");
    }

    @Test
    void whisperToAnotherVisitorIsNotReported(Env env) {
        Fixture fixture = new Fixture(env);
        fixture.join("Visitor_05");
        fixture.join("Visitor_06");

        env.process().command().execute(fixture.last, "msg Visitor_05 hi");

        assertEquals(0, fixture.count(Interaction.WHISPER), "a whisper to a visitor is no whisper interaction");
    }

    @Test
    void whisperToAnOfflineNameIsNotReported(Env env) {
        Fixture fixture = new Fixture(env);
        fixture.join("Visitor_07");

        env.process().command().execute(fixture.last, "msg Ghost_99 hi");

        assertEquals(0, fixture.count(Interaction.WHISPER), "a whisper to an offline name is not counted");
    }

    @Test
    void scriptedReplyDeliveredToAConnectedVisitorIsReported(Env env) {
        Fixture fixture = new Fixture(env);
        Player visitor = fixture.join("Visitor_08");
        fixture.simulation.onVisitorChat(visitor, "hi " + fixture.simulation.fakeNames().get(0));

        fixture.run(10);

        assertEquals(1, fixture.count(Interaction.REPLY), "the delivered reply is one reply");
    }

    @Test
    void replyDueForAVisitorWhoLeftIsNotReported(Env env) {
        Fixture fixture = new Fixture(env);
        Player visitor = fixture.join("Visitor_09");
        fixture.simulation.onVisitorChat(visitor, "hi " + fixture.simulation.fakeNames().get(0));
        env.process().eventHandler().call(new PlayerDisconnectEvent(visitor));

        fixture.run(10);

        assertEquals(0, fixture.count(Interaction.REPLY), "a reply to a visitor who has left is not counted");
    }

    @Test
    void joinGreetingIsNotReported(Env env) {
        Fixture fixture = new Fixture(env);
        fixture.join("Visitor_10");

        fixture.run(15);

        assertEquals(0, fixture.count(Interaction.REPLY), "a join greeting answers nothing the visitor did");
    }

    /** One simulation on the process of one test, with a sink that records every interaction. */
    private static final class Fixture {
        private final Env env;
        private final ManualClock clock = new ManualClock();
        private final List<Interaction> seen = new ArrayList<>();
        private final Simulation simulation;
        private Player last;

        Fixture(Env env) {
            this.env = env;
            this.simulation = Simulation.start(env.process(), SETTINGS, clock, () -> 0,
                    (kind, visitor) -> seen.add(kind));
        }

        Player join(String name) {
            TestConnection connection = env.createConnection(new GameProfile(
                    UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
            last = connection.connect(env.createEmptyInstance(), SPAWN);
            return last;
        }

        int count(Interaction kind) {
            return Collections.frequency(seen, kind);
        }

        void run(int seconds) {
            for (int second = 0; second < seconds; second++) {
                clock.advance(Duration.ofSeconds(1));
                for (int tick = 0; tick < 20; tick++) {
                    env.tick();
                }
            }
        }
    }

    /** A clock the test moves by hand. */
    private static final class ManualClock extends Clock {
        private Instant now = Instant.parse("2026-12-05T10:00:00Z");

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
