package net.onelitefeather.lanius.sim.lobby;

import net.minestom.server.coordinate.Pos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Decides what one lobby NPC does next. It is pure logic: it reads positions and a clock value and returns an
 * {@link Action}, and it never touches a Minestom entity. All randomness comes from the injected generator, so the
 * same seed and the same inputs give the same actions.
 */
public final class NpcWalker {

    /** Walking speed of a player in blocks per second. */
    static final double SPEED_BLOCKS_PER_SECOND = 4.3;
    /** A visitor closer than this (in blocks) is looked at. */
    static final double VISITOR_RANGE = 6.0;
    static final long IDLE_MIN_MILLIS = 2_000L;
    static final long IDLE_MAX_MILLIS = 20_000L;
    private static final double ARRIVE_DISTANCE = 0.05;
    private static final int IDLE_ONE_IN = 4;
    private static final int JUMP_ONE_IN = 200;
    private static final int SNEAK_ONE_IN = 100;

    /** One decision for one tick. */
    sealed interface Action permits Move, Idle, Look, Jump, Sneak {
    }

    /** Walk towards {@code target}. */
    record Move(Pos target) implements Action {
    }

    /** Stand still until {@code untilMillis}. */
    record Idle(long untilMillis) implements Action {
    }

    /** Turn head and body towards {@code at}, without moving. */
    record Look(Pos at) implements Action {
    }

    /** Jump in place. */
    record Jump() implements Action {
    }

    /** Sneak for this tick. */
    record Sneak() implements Action {
    }

    private final List<Pos> waypoints;
    private final RandomGenerator random;
    private @Nullable Pos target;
    private long idleUntilMillis = Long.MIN_VALUE;

    /**
     * @param waypoints walkable points the NPC moves between; must not be empty
     * @param random    the only source of randomness
     */
    public NpcWalker(List<Pos> waypoints, RandomGenerator random) {
        if (waypoints.isEmpty()) {
            throw new IllegalArgumentException("an NPC needs at least one waypoint");
        }
        this.waypoints = List.copyOf(waypoints);
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * Returns the decision for this tick.
     *
     * @param current        where the NPC stands now
     * @param nearestVisitor the closest visitor, or {@code null} when there is none
     * @param nowMillis      the current time, from the injected clock
     */
    public Action next(Pos current, @Nullable Pos nearestVisitor, long nowMillis) {
        if (nearestVisitor != null && current.distance(nearestVisitor) <= VISITOR_RANGE) {
            return new Look(nearestVisitor);
        }
        if (nowMillis < idleUntilMillis) {
            return new Idle(idleUntilMillis);
        }
        if (target == null || horizontalDistance(current, target) < ARRIVE_DISTANCE) {
            target = null;
            if (random.nextInt(IDLE_ONE_IN) == 0) {
                long pause = IDLE_MIN_MILLIS + random.nextLong(IDLE_MAX_MILLIS - IDLE_MIN_MILLIS + 1);
                idleUntilMillis = nowMillis + pause;
                return new Idle(idleUntilMillis);
            }
            target = pickTarget();
        }
        if (random.nextInt(JUMP_ONE_IN) == 0) {
            return new Jump();
        }
        if (random.nextInt(SNEAK_ONE_IN) == 0) {
            return new Sneak();
        }
        return new Move(target);
    }

    /**
     * Moves {@code from} towards {@code to} by the distance a player walks in {@code elapsedMillis}, and never past
     * {@code to}.
     */
    static Pos advance(Pos from, Pos to, long elapsedMillis) {
        double maxStep = SPEED_BLOCKS_PER_SECOND * elapsedMillis / 1000.0;
        double distance = from.distance(to);
        if (distance <= maxStep) {
            return to;
        }
        double fraction = maxStep / distance;
        return new Pos(
                from.x() + (to.x() - from.x()) * fraction,
                from.y() + (to.y() - from.y()) * fraction,
                from.z() + (to.z() - from.z()) * fraction,
                from.yaw(), from.pitch());
    }

    /** Yaw in degrees that turns a body at {@code from} towards {@code to}, in the Minecraft convention. */
    static float yawToward(Pos from, Pos to) {
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private Pos pickTarget() {
        return waypoints.get(random.nextInt(waypoints.size()));
    }

    private static double horizontalDistance(Pos a, Pos b) {
        double dx = a.x() - b.x();
        double dz = a.z() - b.z();
        return Math.sqrt(dx * dx + dz * dz);
    }
}
