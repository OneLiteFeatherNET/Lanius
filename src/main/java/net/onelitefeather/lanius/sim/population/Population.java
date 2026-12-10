package net.onelitefeather.lanius.sim.population;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The online set of fake players as seen by one pod. The set itself is {@link OnlineSet}, a pure function of the clock;
 * this class only remembers the set of the previous {@link #step()} to announce the joins and leaves between two
 * steps. A new pod announces nothing for its initial set. Fake players never take a connection.
 */
public final class Population {

    /** One join or one leave. */
    public record Change(FakeIdentity who, boolean joined) {
    }

    /** A snapshot of one online fake player. */
    public record OnlineFake(FakeIdentity identity, int latencyMs, boolean afk) {
    }

    private final OnlineSet set;
    private final Clock clock;
    private List<FakeIdentity> previous;

    public Population(FakeIdentityPool pool, Clock clock, ZoneId zone, long seed, int min, int max) {
        this(pool, clock, zone, seed, min, max, Restart.disabled());
    }

    /** @param restart the daily restart whose downtime and ramp shape the online count */
    public Population(FakeIdentityPool pool, Clock clock, ZoneId zone, long seed, int min, int max, Restart restart) {
        Objects.requireNonNull(pool, "pool");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.set = new OnlineSet(pool, Objects.requireNonNull(zone, "zone"), seed, min, max,
                Objects.requireNonNull(restart, "restart"));
    }

    /**
     * Compares the online set at the clock with the set of the previous step and returns the difference: leaves first,
     * then joins. The first step only remembers the set and returns no change.
     */
    public List<Change> step() {
        List<FakeIdentity> current = set.at(clock.instant());
        List<FakeIdentity> before = previous;
        previous = current;
        if (before == null) {
            return List.of();
        }
        Set<FakeIdentity> now = new HashSet<>(current);
        Set<FakeIdentity> was = new HashSet<>(before);
        List<Change> changes = new ArrayList<>();
        for (FakeIdentity identity : before) {
            if (!now.contains(identity)) {
                changes.add(new Change(identity, false));
            }
        }
        for (FakeIdentity identity : current) {
            if (!was.contains(identity)) {
                changes.add(new Change(identity, true));
            }
        }
        return List.copyOf(changes);
    }

    /** Snapshots of the online fake players at the clock, staff first. */
    public List<OnlineFake> online() {
        return onlineAt(clock.instant());
    }

    /** Snapshots of the online fake players at {@code now}. */
    public List<OnlineFake> onlineAt(Instant now) {
        List<FakeIdentity> online = set.at(now);
        List<OnlineFake> snapshot = new ArrayList<>(online.size());
        for (FakeIdentity identity : online) {
            snapshot.add(new OnlineFake(identity, set.latencyMs(identity, now), set.afk(identity, now)));
        }
        return List.copyOf(snapshot);
    }

    /** The number of online fake players at the clock. */
    public int count() {
        return set.at(clock.instant()).size();
    }

    /** Up to {@code size} online fake players at {@code now}, in the order of the five-second sample bucket. */
    public List<FakeIdentity> pingSample(Instant now, int size) {
        return set.sampleAt(now, size);
    }
}
