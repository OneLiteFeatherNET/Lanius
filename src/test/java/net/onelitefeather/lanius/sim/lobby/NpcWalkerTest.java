package net.onelitefeather.lanius.sim.lobby;

import net.minestom.server.coordinate.Pos;
import net.onelitefeather.lanius.sim.lobby.NpcWalker.Action;
import net.onelitefeather.lanius.sim.lobby.NpcWalker.Idle;
import net.onelitefeather.lanius.sim.lobby.NpcWalker.Jump;
import net.onelitefeather.lanius.sim.lobby.NpcWalker.Look;
import net.onelitefeather.lanius.sim.lobby.NpcWalker.Move;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcWalkerTest {

    private static final long TICK_MILLIS = 50L;
    private static final List<Pos> WAYPOINTS = List.of(
            new Pos(0.5, 64, 0.5), new Pos(10.5, 64, 0.5), new Pos(0.5, 64, 10.5));

    @Test
    void idlePauseLastsBetweenTwoAndTwentySeconds() {
        Step idle = firstStep(41L, step -> step.action() instanceof Idle);

        long duration = ((Idle) idle.action()).untilMillis() - idle.nowMillis();
        assertTrue(duration >= 2_000 && duration <= 20_000, "idle lasted " + duration + " ms");
    }

    @Test
    void walkingTowardTheTargetReducesTheDistance() {
        Step move = firstStep(2L, step -> step.action() instanceof Move);
        Pos target = ((Move) move.action()).target();
        Pos before = move.from();

        assertTrue(WAYPOINTS.contains(target), "the target is one of the waypoints");
        Pos after = NpcWalker.advance(before, target, TICK_MILLIS);
        assertTrue(after.distance(target) < before.distance(target),
                "one tick of walking brings the NPC closer to its target");
    }

    @Test
    void walkingSpeedIsAboutFourPointThreeBlocksPerSecond() {
        Pos from = new Pos(0.5, 64, 0.5);
        Pos to = new Pos(100.5, 64, 0.5);

        Pos after = NpcWalker.advance(from, to, 1_000L);

        assertEquals(4.3, after.distance(from), 0.01, "one second of walking covers 4.3 blocks");
    }

    @Test
    void lookAtsVisitorWhoIsWithinSixBlocks() {
        NpcWalker walker = new NpcWalker(WAYPOINTS, new Random(3));
        Pos visitor = new Pos(3.5, 64, 0.5);

        Action action = walker.next(WAYPOINTS.get(0), visitor, 0L);

        assertInstanceOf(Look.class, action, "a visitor within 6 blocks is looked at");
        assertEquals(visitor, ((Look) action).at());
    }

    @Test
    void ignoresVisitorWhoIsOutsideSixBlocks() {
        NpcWalker walker = new NpcWalker(WAYPOINTS, new Random(3));
        Pos visitor = new Pos(7.5, 64, 0.5);

        Action action = walker.next(WAYPOINTS.get(0), visitor, 0L);

        assertFalse(action instanceof Look, "a visitor 7 blocks away is not looked at");
    }

    @Test
    void occasionallyJumps() {
        NpcWalker walker = new NpcWalker(WAYPOINTS, new Random(4));
        boolean jumped = false;
        long now = 0;
        for (int i = 0; i < 5_000 && !jumped; i++) {
            jumped = walker.next(WAYPOINTS.get(0), null, now) instanceof Jump;
            now += TICK_MILLIS;
        }

        assertTrue(jumped, "a seeded walker jumps within 5000 decisions");
    }

    @Test
    void sameSeedGivesTheSameActionSequence() {
        List<String> first = actionSequence(77L);
        List<String> second = actionSequence(77L);

        assertEquals(first, second, "the same seed and inputs give the same actions");
    }

    @Test
    void differentSeedsGiveDifferentActionSequences() {
        assertFalse(actionSequence(77L).equals(actionSequence(78L)),
                "a different seed changes the walk");
    }

    private record Step(long nowMillis, Pos from, Action action) {
    }

    /** Runs a walker against its own movement until a step matches, or fails the test. */
    private static Step firstStep(long seed, java.util.function.Predicate<Step> wanted) {
        NpcWalker walker = new NpcWalker(WAYPOINTS, new Random(seed));
        Pos current = new Pos(5.5, 64, 5.5);
        long now = 0;
        for (int i = 0; i < 20_000; i++) {
            Action action = walker.next(current, null, now);
            Step step = new Step(now, current, action);
            if (wanted.test(step)) {
                return step;
            }
            if (action instanceof Move move) {
                current = NpcWalker.advance(current, move.target(), TICK_MILLIS);
            }
            now += TICK_MILLIS;
        }
        throw new AssertionError("no matching step for seed " + seed);
    }

    private static List<String> actionSequence(long seed) {
        NpcWalker walker = new NpcWalker(WAYPOINTS, new Random(seed));
        List<String> actions = new ArrayList<>();
        Pos current = WAYPOINTS.get(0);
        long now = 0;
        for (int i = 0; i < 2_000; i++) {
            Action action = walker.next(current, null, now);
            actions.add(action.toString());
            if (action instanceof Move move) {
                current = NpcWalker.advance(current, move.target(), TICK_MILLIS);
            }
            now += TICK_MILLIS;
        }
        return actions;
    }
}
