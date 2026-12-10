package net.onelitefeather.lanius.sim.population;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * The daily restart as a pure function of (seed, instant, zone, configured time). Two pods with the same
 * configuration agree on the restart, its downtime and the ramp at the same second, so no state is kept.
 *
 * <p>The restart of a date is at the configured local time on that date. Its downtime is 45 to 90 seconds, chosen
 * by the seed and the date. After the downtime the population ramps up over {@link #RAMP}: the online cap is
 * {@code ceil(target * elapsed / 600 s)}, so the count rises linearly to the curve.
 */
public final class Restart {

    /** Where an instant lies relative to the restart. */
    public enum State {
        /** No restart is in progress. */
        UP,
        /** The downtime: nothing is answered and no fake player is online. */
        DOWN,
        /** The ramp after the downtime: the online cap grows linearly. */
        RAMP
    }

    static final Duration RAMP = Duration.ofMinutes(10);
    static final int MIN_DOWNTIME_SECONDS = 45;
    /** The downtime is MIN_DOWNTIME_SECONDS plus a value in [0, DOWNTIME_SPAN_SECONDS), so 45 to 90 inclusive. */
    static final int DOWNTIME_SPAN_SECONDS = 46;
    private static final long DOWNTIME_SALT = 0x52455354L;

    private final @Nullable LocalTime at;
    private final ZoneId zone;
    private final long seed;

    /** A schedule that never restarts. */
    public static Restart disabled() {
        return new Restart(null, ZoneId.of("UTC"), 0L);
    }

    /**
     * @param at   the local time of the restart, or null for no restart
     * @param zone the zone the local time is read in
     * @param seed the seed that chooses the downtime of each date
     */
    public Restart(@Nullable LocalTime at, ZoneId zone, long seed) {
        this.at = at;
        this.zone = zone;
        this.seed = seed;
    }

    public boolean enabled() {
        return at != null;
    }

    /** The restart instant of a date: the configured local time in the zone; a gap of daylight saving moves it forward. */
    public Instant instantOn(LocalDate date) {
        return ZonedDateTime.of(date, requireTime(), zone).toInstant();
    }

    /** The downtime of a date, between 45 and 90 seconds, equal for every instance with the same seed. */
    public Duration downtimeOn(LocalDate date) {
        long hash = SeededHash.mix(seed ^ DOWNTIME_SALT, date.toEpochDay());
        return Duration.ofSeconds(MIN_DOWNTIME_SECONDS + (long) (SeededHash.unit(hash) * DOWNTIME_SPAN_SECONDS));
    }

    /** The state at {@code now}, from the most recent restart at or before it. */
    public State stateAt(Instant now) {
        return window(now).state();
    }

    /**
     * The online cap at {@code now} for a target: none while down, a linear ramp for the ten minutes after the
     * downtime, the target otherwise. A disabled schedule caps nothing.
     */
    public int cap(Instant now, int target) {
        Window window = window(now);
        return switch (window.state()) {
            case UP -> target;
            case DOWN -> 0;
            case RAMP -> {
                long rampMillis = RAMP.toMillis();
                long elapsedMillis = window.rampElapsed().toMillis();
                long ceiling = (target * elapsedMillis + rampMillis - 1) / rampMillis;
                yield (int) Math.min(target, ceiling);
            }
        };
    }

    /** The first restart instant after {@code now}, or empty when the schedule is disabled. */
    public Optional<Instant> nextAfter(Instant now) {
        if (!enabled()) {
            return Optional.empty();
        }
        LocalDate today = now.atZone(zone).toLocalDate();
        for (LocalDate date : new LocalDate[] {today, today.plusDays(1)}) {
            Instant restart = instantOn(date);
            if (restart.isAfter(now)) {
                return Optional.of(restart);
            }
        }
        return Optional.empty();
    }

    /** The local date of a restart instant in the zone; the countdown keys its lines by it. */
    public LocalDate dateOf(Instant restart) {
        return restart.atZone(zone).toLocalDate();
    }

    private Window window(Instant now) {
        if (!enabled()) {
            return new Window(State.UP, Duration.ZERO);
        }
        LocalDate today = now.atZone(zone).toLocalDate();
        for (LocalDate date : new LocalDate[] {today, today.minusDays(1)}) {
            Instant restart = instantOn(date);
            if (!restart.isAfter(now)) {
                Duration elapsed = Duration.between(restart, now);
                Duration downtime = downtimeOn(date);
                if (elapsed.compareTo(downtime) < 0) {
                    return new Window(State.DOWN, Duration.ZERO);
                }
                Duration rampElapsed = elapsed.minus(downtime);
                return rampElapsed.compareTo(RAMP) < 0
                        ? new Window(State.RAMP, rampElapsed)
                        : new Window(State.UP, Duration.ZERO);
            }
        }
        return new Window(State.UP, Duration.ZERO);
    }

    private LocalTime requireTime() {
        if (at == null) {
            throw new IllegalStateException("the restart is disabled");
        }
        return at;
    }

    private record Window(State state, Duration rampElapsed) {
    }
}
