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
 * <p>There is one seat per possible regular player, {@code max} seats in all. The regular pool is split into disjoint
 * groups, one per seat, by a hash of (seed, identity). Seat j is filled while j is below the regular part of the curve
 * target. Each seat has its own block length of 40 to 160 minutes and its own phase. In block k the seat is held by one
 * name of its group, chosen by a hash of (seed, seat, k), so the same name can hold several blocks in a row. The online
 * regulars are the holders of the filled seats. Staff take a fixed prefix of the count: one MOD or ADMIN from 10:00
 * local time, chosen by the hash of the day, and the OWNER on some evenings from 19:00 to 23:00.
 */
public final class OnlineSet {

    static final int MIN_BLOCK_MINUTES = 40;
    static final int MAX_BLOCK_MINUTES = 160;
    private static final int STAFF_FROM_HOUR = 10;
    private static final int OWNER_FROM_HOUR = 19;
    private static final int OWNER_UNTIL_HOUR = 23;
    private static final double OWNER_EVENING_SHARE = 0.4;
    private static final long OWNER_SALT = 0x4F574E4552L;
    private static final long MOD_SALT = 0x4D4F44L;
    private static final long GROUP_SALT = 1L;
    private static final long LENGTH_SALT = 2L;
    private static final long PHASE_SALT = 3L;
    private static final long HOLDER_SALT = 4L;
    private static final long SAMPLE_SALT = 5L;
    private static final long DRIFT_SALT = 6L;
    private static final long AFK_SALT = 7L;
    private static final long SAMPLE_BUCKET_SECONDS = 5L;
    private static final long DRIFT_BUCKET_SECONDS = 10L;
    private static final long AFK_BUCKET_SECONDS = 300L;
    private static final double AFK_SHARE = 0.15;
    private static final int MIN_LATENCY = 15;
    private static final int MAX_LATENCY = 180;
    private static final int BASE_LATENCY_SPREAD = 150;
    private static final int MAX_DRIFT = 10;

    /** The name groups, one per seat; disjoint, and each non-empty. */
    private final List<List<FakeIdentity>> groups;
    private final FakeIdentity owner;
    private final FakeIdentity[] modsAndAdmins;
    private final ZoneId zone;
    private final long seed;
    private final int min;
    private final int max;
    private final Restart restart;

    public OnlineSet(FakeIdentityPool pool, ZoneId zone, long seed, int min, int max) {
        this(pool, zone, seed, min, max, Restart.disabled());
    }

    /** @param restart caps the online count during the daily restart's downtime and ramp */
    public OnlineSet(FakeIdentityPool pool, ZoneId zone, long seed, int min, int max, Restart restart) {
        Objects.requireNonNull(pool, "pool");
        this.restart = Objects.requireNonNull(restart, "restart");
        this.zone = Objects.requireNonNull(zone, "zone");
        if (min < 0 || min > max) {
            throw new IllegalArgumentException("bounds must satisfy 0 <= min <= max: " + min + ", " + max);
        }
        this.seed = seed;
        this.min = min;
        this.max = max;
        List<FakeIdentity> regulars = pool.all().stream()
                .filter(identity -> identity.rank() != Rank.OWNER
                        && identity.rank() != Rank.ADMIN
                        && identity.rank() != Rank.MOD)
                .sorted(Comparator.comparingLong(identity ->
                        SeededHash.mix(seedOf(GROUP_SALT), identityKey(identity))))
                .toList();
        if (regulars.size() < max) {
            throw new IllegalArgumentException("the " + regulars.size() + " regular names cannot fill " + max + " seats");
        }
        List<List<FakeIdentity>> split = new ArrayList<>(max);
        for (int seat = 0; seat < max; seat++) {
            split.add(new ArrayList<>());
        }
        for (int i = 0; i < regulars.size(); i++) {
            split.get(i % max).add(regulars.get(i));
        }
        this.groups = split.stream().map(List::copyOf).toList();
        this.owner = pool.staff().stream()
                .filter(identity -> identity.rank() == Rank.OWNER)
                .findFirst()
                .orElseThrow();
        this.modsAndAdmins = pool.staff().stream()
                .filter(identity -> identity.rank() == Rank.MOD || identity.rank() == Rank.ADMIN)
                .toArray(FakeIdentity[]::new);
    }

    /** The online fake players at {@code now}, staff first, then the holders of the filled seats. */
    public List<FakeIdentity> at(Instant now) {
        int target = restart.cap(now, PopulationCurve.target(now, zone, seed, min, max));
        List<FakeIdentity> members = new ArrayList<>(target);
        for (FakeIdentity staff : staffAt(now)) {
            if (members.size() < target) {
                members.add(staff);
            }
        }
        int regularTarget = target - members.size();
        long epochSecond = now.getEpochSecond();
        for (int seat = 0; seat < regularTarget; seat++) {
            members.add(holder(seat, epochSecond));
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

    /** The number of seats, one per possible regular player. */
    int seats() {
        return max;
    }

    /** The names that may hold a seat, in the order of the group. */
    List<FakeIdentity> groupOf(int seat) {
        return groups.get(seat);
    }

    /** Length of the block of a seat, in seconds. */
    long blockSeconds(int seat) {
        long span = MAX_BLOCK_MINUTES - MIN_BLOCK_MINUTES + 1;
        long minutes = MIN_BLOCK_MINUTES + (long) (SeededHash.unit(seatHash(LENGTH_SALT, seat)) * span);
        return minutes * 60;
    }

    /** Offset of the blocks of a seat, in seconds from the epoch. */
    long phaseSeconds(int seat) {
        return (long) (SeededHash.unit(seatHash(PHASE_SALT, seat)) * blockSeconds(seat));
    }

    /** The block a seat is in at {@code now}. It changes only at the boundary of the seat's block. */
    long blockIndex(int seat, Instant now) {
        return Math.floorDiv(now.getEpochSecond() + phaseSeconds(seat), blockSeconds(seat));
    }

    /** The name that holds a seat at {@code now}. */
    FakeIdentity holderOf(int seat, Instant now) {
        return holder(seat, now.getEpochSecond());
    }

    private FakeIdentity holder(int seat, long epochSecond) {
        List<FakeIdentity> group = groups.get(seat);
        long block = Math.floorDiv(epochSecond + phaseSeconds(seat), blockSeconds(seat));
        long pick = SeededHash.mix(seatHash(HOLDER_SALT, seat), block);
        return group.get((int) Math.floorMod(pick, group.size()));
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

    private long seedOf(long salt) {
        return SeededHash.mix(seed, salt);
    }

    private long seatHash(long salt, int seat) {
        return SeededHash.mix(seedOf(salt), seat);
    }

    /** A 64-bit key of an identity under this seed. */
    private long identityKey(FakeIdentity identity) {
        return SeededHash.mix(SeededHash.mix(seed, identity.uuid().getMostSignificantBits()),
                identity.uuid().getLeastSignificantBits());
    }
}
