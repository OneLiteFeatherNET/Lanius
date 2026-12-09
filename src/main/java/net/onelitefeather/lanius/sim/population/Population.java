package net.onelitefeather.lanius.sim.population;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * The online set of fake players. {@link #step()} is called about once per second and moves the
 * set towards {@link PopulationCurve#target} by at most one join or one leave, and only after a
 * cooldown of 5 to 8 seconds, so at most 12 changes fall in any 60 seconds. Staff rules: a MOD or ADMIN is online from 10:00 to midnight, and the
 * OWNER is online some evenings between 19:00 and 23:00. Fake players never take a connection.
 */
public final class Population {

    /** One join or one leave. */
    public record Change(FakeIdentity who, boolean joined) {
    }

    /** A snapshot of one online fake player. */
    public record OnlineFake(FakeIdentity identity, int latencyMs, boolean afk, Instant since, Instant endsAt) {
    }

    private static final int MIN_COOLDOWN_SECONDS = 5;
    private static final int COOLDOWN_CHOICES = 4;
    private static final Duration MIN_SESSION = Duration.ofMinutes(10);
    private static final long SESSION_SPREAD_SECONDS = Duration.ofMinutes(170).toSeconds();
    private static final int MIN_LATENCY = 15;
    private static final int MAX_LATENCY = 180;
    private static final int BASE_LATENCY_SPREAD = 150;
    private static final int MAX_DRIFT = 10;
    private static final double AFK_CHANCE_PER_STEP = 0.001;
    private static final int AFK_MIN_SECONDS = 60;
    private static final int AFK_SPREAD_SECONDS = 240;
    private static final double BASE_JOIN_WEIGHT = 0.2;
    private static final int STAFF_FROM_HOUR = 10;
    private static final int OWNER_FROM_HOUR = 19;
    private static final int OWNER_UNTIL_HOUR = 23;
    private static final double OWNER_EVENING_SHARE = 0.4;
    private static final long OWNER_SALT = 0x4F574E4552L;

    private final List<FakeIdentity> regulars;
    private final FakeIdentity owner;
    private final FakeIdentity[] modsAndAdmins;
    private final Clock clock;
    private final ZoneId zone;
    private final long seed;
    private final int min;
    private final int max;
    private final RandomGenerator random;
    private final Map<String, Member> online = new LinkedHashMap<>();
    private Instant nextChangeAt;

    public Population(FakeIdentityPool pool, Clock clock, ZoneId zone, long seed, int min, int max,
            RandomGenerator random) {
        Objects.requireNonNull(pool, "pool");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.zone = Objects.requireNonNull(zone, "zone");
        this.random = Objects.requireNonNull(random, "random");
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

    /** Advances the simulation by one step. Returns at most one change. */
    public List<Change> step() {
        Instant now = clock.instant();
        updateLivingDetails(now);
        if (nextChangeAt != null && now.isBefore(nextChangeAt)) {
            return List.of();
        }
        Change change = nextChange(now);
        if (change == null) {
            return List.of();
        }
        nextChangeAt = now.plusSeconds(MIN_COOLDOWN_SECONDS + random.nextInt(COOLDOWN_CHOICES));
        return List.of(change);
    }

    /**
     * Fills the online set up to the current target at once, without the cooldown, so that a fresh server already
     * shows its population. Call it once, before the first {@link #step()}. Returns the joins it made.
     */
    public List<Change> prefill() {
        List<Change> joins = new ArrayList<>();
        Instant now = clock.instant();
        int target = PopulationCurve.target(now, zone, seed, min, max);
        while (online.size() < target) {
            Change change = joinRegular(now);
            if (change == null) {
                break;
            }
            joins.add(change);
        }
        return joins;
    }

    /** Snapshots of the online fake players, in the order they joined. */
    public List<OnlineFake> online() {
        List<OnlineFake> snapshot = new ArrayList<>(online.size());
        for (Member member : online.values()) {
            snapshot.add(new OnlineFake(member.identity, member.latency(), member.afk, member.since,
                    member.endsAt));
        }
        return List.copyOf(snapshot);
    }

    public int count() {
        return online.size();
    }

    private Change nextChange(Instant now) {
        ZonedDateTime local = now.atZone(zone);
        Change ownerLeaves = ownerLeavesIfEnded(now);
        if (ownerLeaves != null) {
            return ownerLeaves;
        }
        Change staff = staffPresence(now, local);
        if (staff != null) {
            return staff;
        }
        Change ownerJoins = ownerJoinsIfEvening(now, local);
        if (ownerJoins != null) {
            return ownerJoins;
        }
        int target = PopulationCurve.target(now, zone, seed, min, max);
        if (online.size() < target) {
            return joinRegular(now);
        }
        if (online.size() > target) {
            return leaveEnded(now, local);
        }
        return null;
    }

    private Change ownerLeavesIfEnded(Instant now) {
        Member member = online.get(key(owner));
        if (member == null || member.endsAt.isAfter(now)) {
            return null;
        }
        online.remove(key(owner));
        return new Change(owner, false);
    }

    private Change staffPresence(Instant now, ZonedDateTime local) {
        if (local.getHour() < STAFF_FROM_HOUR || anyModOrAdminOnline()) {
            return null;
        }
        List<FakeIdentity> offline = new ArrayList<>();
        for (FakeIdentity identity : modsAndAdmins) {
            if (!online.containsKey(key(identity))) {
                offline.add(identity);
            }
        }
        if (offline.isEmpty()) {
            return null;
        }
        FakeIdentity chosen = offline.get(random.nextInt(offline.size()));
        return join(chosen, now, now.plus(sessionLength()));
    }

    private Change ownerJoinsIfEvening(Instant now, ZonedDateTime local) {
        int hour = local.getHour();
        if (hour < OWNER_FROM_HOUR || hour >= OWNER_UNTIL_HOUR || online.containsKey(key(owner))) {
            return null;
        }
        if (!ownerOnlineTonight(local.toLocalDate())) {
            return null;
        }
        Instant endsAt = local.toLocalDate().atTime(OWNER_UNTIL_HOUR, 0).atZone(zone).toInstant();
        return join(owner, now, endsAt);
    }

    private boolean ownerOnlineTonight(LocalDate date) {
        return SeededHash.unit(SeededHash.mix(seed ^ OWNER_SALT, date.toEpochDay())) < OWNER_EVENING_SHARE;
    }

    private Change joinRegular(Instant now) {
        List<FakeIdentity> candidates = new ArrayList<>();
        double total = 0;
        for (FakeIdentity identity : regulars) {
            if (!online.containsKey(key(identity))) {
                candidates.add(identity);
                total += BASE_JOIN_WEIGHT + affinity(identity);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        double pick = random.nextDouble() * total;
        FakeIdentity chosen = candidates.get(candidates.size() - 1);
        for (FakeIdentity identity : candidates) {
            pick -= BASE_JOIN_WEIGHT + affinity(identity);
            if (pick < 0) {
                chosen = identity;
                break;
            }
        }
        return join(chosen, now, now.plus(sessionLength()));
    }

    private Change leaveEnded(Instant now, ZonedDateTime local) {
        boolean staffWindow = local.getHour() >= STAFF_FROM_HOUR;
        long modsAndAdminsOnline = online.values().stream()
                .filter(member -> isModOrAdmin(member.identity))
                .count();
        List<Member> eligible = new ArrayList<>();
        for (Member member : online.values()) {
            if (member.endsAt.isAfter(now) || member.identity.rank() == Rank.OWNER) {
                continue;
            }
            boolean lastStaffInWindow = staffWindow && isModOrAdmin(member.identity) && modsAndAdminsOnline <= 1;
            if (!lastStaffInWindow) {
                eligible.add(member);
            }
        }
        if (eligible.isEmpty()) {
            return null;
        }
        Member leaving = eligible.get(random.nextInt(eligible.size()));
        online.remove(key(leaving.identity));
        return new Change(leaving.identity, false);
    }

    private Change join(FakeIdentity who, Instant now, Instant endsAt) {
        online.put(key(who), new Member(who, now, endsAt, baseLatency(who)));
        return new Change(who, true);
    }

    private Duration sessionLength() {
        return MIN_SESSION.plusSeconds(random.nextLong(SESSION_SPREAD_SECONDS));
    }

    private boolean anyModOrAdminOnline() {
        for (FakeIdentity identity : modsAndAdmins) {
            if (online.containsKey(key(identity))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isModOrAdmin(FakeIdentity identity) {
        return identity.rank() == Rank.MOD || identity.rank() == Rank.ADMIN;
    }

    private void updateLivingDetails(Instant now) {
        for (Member member : online.values()) {
            member.drift = Math.clamp(member.drift + random.nextInt(5) - 2, -MAX_DRIFT, MAX_DRIFT);
            if (member.afk && !now.isBefore(member.afkUntil)) {
                member.afk = false;
            } else if (!member.afk && random.nextDouble() < AFK_CHANCE_PER_STEP) {
                member.afk = true;
                member.afkUntil = now.plusSeconds(AFK_MIN_SECONDS + random.nextInt(AFK_SPREAD_SECONDS));
            }
        }
    }

    private double affinity(FakeIdentity identity) {
        return SeededHash.unit(SeededHash.mix(seed, identity.uuid().getMostSignificantBits()));
    }

    private int baseLatency(FakeIdentity identity) {
        double unit = SeededHash.unit(SeededHash.mix(seed, identity.uuid().getLeastSignificantBits()));
        return MIN_LATENCY + (int) (unit * BASE_LATENCY_SPREAD);
    }

    private static String key(FakeIdentity identity) {
        return identity.name().toLowerCase(Locale.ROOT);
    }

    /** Mutable state of one online fake player. */
    private static final class Member {

        private final FakeIdentity identity;
        private final Instant since;
        private final Instant endsAt;
        private final int baseLatency;
        private int drift;
        private boolean afk;
        private Instant afkUntil = Instant.EPOCH;

        Member(FakeIdentity identity, Instant since, Instant endsAt, int baseLatency) {
            this.identity = identity;
            this.since = since;
            this.endsAt = endsAt;
            this.baseLatency = baseLatency;
        }

        int latency() {
            return Math.clamp(baseLatency + drift, MIN_LATENCY, MAX_LATENCY);
        }
    }
}
