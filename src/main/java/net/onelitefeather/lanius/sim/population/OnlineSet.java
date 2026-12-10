package net.onelitefeather.lanius.sim.population;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Which fake players are online at an instant, as a pure function of the seed, the zone, the bounds and the instant.
 * No state is kept, so two pods with the same configuration agree at the same second, whatever their start time.
 *
 * <p>Each regular identity has a rotation window of 10 to 170 minutes, staggered from the windows of the others by a
 * seeded phase. In window k its priority is a hash of (seed, identity, k). The online regulars are the highest
 * priorities at the instant, and their number is the rest of {@link PopulationCurve#target}. Staff come first: one MOD
 * or ADMIN from 10:00 local time, chosen by the hash of the day, and the OWNER on some evenings from 19:00 to 23:00.
 * Staff take their places in the target count.
 */
public final class OnlineSet {

    static final int MIN_WINDOW_MINUTES = 10;
    static final int MAX_WINDOW_MINUTES = 170;
    private static final int STAFF_FROM_HOUR = 10;
    private static final int OWNER_FROM_HOUR = 19;
    private static final int OWNER_UNTIL_HOUR = 23;
    private static final double OWNER_EVENING_SHARE = 0.4;
    private static final long OWNER_SALT = 0x4F574E4552L;
    private static final long MOD_SALT = 0x4D4F44L;
    private static final long LENGTH_SALT = 1L;
    private static final long PHASE_SALT = 2L;
    private static final long PRIORITY_SALT = 3L;
    private static final long SAMPLE_SALT = 4L;
    private static final long DRIFT_SALT = 5L;
    private static final long AFK_SALT = 6L;
    private static final long SAMPLE_BUCKET_SECONDS = 5L;
    private static final long DRIFT_BUCKET_SECONDS = 10L;
    private static final long AFK_BUCKET_SECONDS = 300L;
    private static final double AFK_SHARE = 0.15;
    private static final int MIN_LATENCY = 15;
    private static final int MAX_LATENCY = 180;
    private static final int BASE_LATENCY_SPREAD = 150;
    private static final int MAX_DRIFT = 10;

    private static final Comparator<Ranked> BY_PRIORITY = Comparator
            .comparingDouble(Ranked::priority).reversed()
            .thenComparing(ranked -> ranked.identity().name());

    private record Ranked(FakeIdentity identity, double priority) {
    }

    private final List<FakeIdentity> regulars;
    private final FakeIdentity owner;
    private final FakeIdentity[] modsAndAdmins;
    private final ZoneId zone;
    private final long seed;
    private final int min;
    private final int max;

    public OnlineSet(FakeIdentityPool pool, ZoneId zone, long seed, int min, int max) {
        Objects.requireNonNull(pool, "pool");
        this.zone = Objects.requireNonNull(zone, "zone");
        if (min < 0 || min > max) {
            throw new IllegalArgumentException("bounds must satisfy 0 <= min <= max: " + min + ", " + max);
        }
        this.seed = seed;
        this.min = min;
        this.max = max;
        this.regulars = pool.all().stream()
                .filter(identity -> identity.rank() != Rank.OWNER
                        && identity.rank() != Rank.ADMIN
                        && identity.rank() != Rank.MOD)
                .toList();
        this.owner = pool.staff().stream()
                .filter(identity -> identity.rank() == Rank.OWNER)
                .findFirst()
                .orElseThrow();
        this.modsAndAdmins = pool.staff().stream()
                .filter(identity -> identity.rank() == Rank.MOD || identity.rank() == Rank.ADMIN)
                .toArray(FakeIdentity[]::new);
    }

    /** The online fake players at {@code now}, staff first, then regulars by priority. Its size is the curve target. */
    public List<FakeIdentity> at(Instant now) {
        int target = PopulationCurve.target(now, zone, seed, min, max);
        List<FakeIdentity> members = new ArrayList<>(target);
        for (FakeIdentity staff : staffAt(now)) {
            if (members.size() < target) {
                members.add(staff);
            }
        }
        for (Ranked ranked : rank(now.getEpochSecond())) {
            if (members.size() >= target) {
                break;
            }
            members.add(ranked.identity());
        }
        return List.copyOf(members);
    }

    /**
     * Up to {@code size} names of the online set at {@code now}, ordered by a hash of (seed, identity, five-second
     * bucket). The order changes with the bucket and is the same on every pod.
     */
    public List<FakeIdentity> sampleAt(Instant now, int size) {
        long bucket = Math.floorDiv(now.getEpochSecond(), SAMPLE_BUCKET_SECONDS);
        return at(now).stream()
                .sorted(Comparator
                        .comparingLong((FakeIdentity identity) ->
                                SeededHash.mix(SeededHash.mix(identityKey(identity), SAMPLE_SALT), bucket))
                        .thenComparing(FakeIdentity::name))
                .limit(size)
                .toList();
    }

    /** The latency shown for a fake player at {@code now}: its base latency with a drift that changes every 10 s. */
    public int latencyMs(FakeIdentity identity, Instant now) {
        long key = identityKey(identity);
        long bucket = Math.floorDiv(now.getEpochSecond(), DRIFT_BUCKET_SECONDS);
        int drift = (int) (SeededHash.unit(SeededHash.mix(SeededHash.mix(key, DRIFT_SALT), bucket))
                * (2 * MAX_DRIFT + 1)) - MAX_DRIFT;
        int base = MIN_LATENCY + (int) (SeededHash.unit(SeededHash.mix(key, identity.uuid().getLeastSignificantBits()))
                * BASE_LATENCY_SPREAD);
        return Math.clamp(base + drift, MIN_LATENCY, MAX_LATENCY);
    }

    /** Whether a fake player is away from the keyboard at {@code now}; the state is kept for five minutes at a time. */
    public boolean afk(FakeIdentity identity, Instant now) {
        long bucket = Math.floorDiv(now.getEpochSecond(), AFK_BUCKET_SECONDS);
        return SeededHash.unit(SeededHash.mix(SeededHash.mix(identityKey(identity), AFK_SALT), bucket)) < AFK_SHARE;
    }

    /** Length of the rotation window of an identity, in seconds. */
    long windowLengthSeconds(FakeIdentity identity) {
        return lengthSeconds(identityKey(identity));
    }

    /** Offset of the rotation windows of an identity, in seconds from the epoch. */
    long windowPhaseSeconds(FakeIdentity identity) {
        return phaseSeconds(identityKey(identity), lengthSeconds(identityKey(identity)));
    }

    /** The rotation window an identity is in at {@code epochSecond}. It changes only at the window boundary. */
    long windowIndex(FakeIdentity identity, Instant now) {
        long key = identityKey(identity);
        long length = lengthSeconds(key);
        return Math.floorDiv(now.getEpochSecond() + phaseSeconds(key, length), length);
    }

    private List<Ranked> rank(long epochSecond) {
        List<Ranked> ranked = new ArrayList<>(regulars.size());
        for (FakeIdentity identity : regulars) {
            ranked.add(new Ranked(identity, priority(identity, epochSecond)));
        }
        ranked.sort(BY_PRIORITY);
        return ranked;
    }

    private double priority(FakeIdentity identity, long epochSecond) {
        long key = identityKey(identity);
        long length = lengthSeconds(key);
        long index = Math.floorDiv(epochSecond + phaseSeconds(key, length), length);
        return SeededHash.unit(SeededHash.mix(SeededHash.mix(key, PRIORITY_SALT), index));
    }

    private List<FakeIdentity> staffAt(Instant now) {
        ZonedDateTime local = now.atZone(zone);
        LocalDate date = local.toLocalDate();
        List<FakeIdentity> staff = new ArrayList<>(2);
        if (local.getHour() >= STAFF_FROM_HOUR && modsAndAdmins.length > 0) {
            long pick = Math.floorMod(SeededHash.mix(seed ^ MOD_SALT, date.toEpochDay()), modsAndAdmins.length);
            staff.add(modsAndAdmins[(int) pick]);
        }
        if (local.getHour() >= OWNER_FROM_HOUR && local.getHour() < OWNER_UNTIL_HOUR && ownerOnlineOn(date)) {
            staff.add(owner);
        }
        return staff;
    }

    private boolean ownerOnlineOn(LocalDate date) {
        return SeededHash.unit(SeededHash.mix(seed ^ OWNER_SALT, date.toEpochDay())) < OWNER_EVENING_SHARE;
    }

    private long lengthSeconds(long key) {
        long span = MAX_WINDOW_MINUTES - MIN_WINDOW_MINUTES + 1;
        long minutes = MIN_WINDOW_MINUTES + (long) (SeededHash.unit(SeededHash.mix(key, LENGTH_SALT)) * span);
        return minutes * 60;
    }

    private static long phaseSeconds(long key, long lengthSeconds) {
        return (long) (SeededHash.unit(SeededHash.mix(key, PHASE_SALT)) * lengthSeconds);
    }

    /** A 64-bit key of an identity under this seed. */
    private long identityKey(FakeIdentity identity) {
        return SeededHash.mix(SeededHash.mix(seed, identity.uuid().getMostSignificantBits()),
                identity.uuid().getLeastSignificantBits());
    }
}
