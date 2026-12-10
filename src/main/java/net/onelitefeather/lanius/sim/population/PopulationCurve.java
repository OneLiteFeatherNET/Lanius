package net.onelitefeather.lanius.sim.population;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * The target population as a pure function of an instant, a zone and a seed. The day shape is a
 * cosine sum over the local hour with its trough near 05:30 and its peak near 20:30. Weekends from
 * Friday 18:00 add up to 15 percent. Seeded noise is keyed by the 15-minute slot of the day, so
 * the same slot gets the same noise on every day; between two slots the noise is interpolated
 * linearly, so the target does not jump at a slot boundary.
 */
public final class PopulationCurve {

    private static final double TWO_PI = 2 * Math.PI;
    private static final double PEAK_HOUR = 20.5;
    private static final double PHASE = -Math.PI / 9;
    private static final double SECOND_HARMONIC = 0.3;
    /** Lowest and highest raw value of the shape, sampled over the day. */
    private static final double RAW_LOW = -0.8196;
    private static final double RAW_HIGH = 1.2917;
    private static final double WEEKEND_UPLIFT = 0.15;
    private static final double NOISE_AMPLITUDE = 3.0;
    private static final int SLOTS_PER_DAY = 24 * 4;
    private static final double SECONDS_PER_SLOT = 15 * 60.0;

    private PopulationCurve() {
    }

    public static int target(Instant now, ZoneId zone, long seed, int min, int max) {
        if (min < 0 || min > max) {
            throw new IllegalArgumentException("bounds must satisfy 0 <= min <= max: " + min + ", " + max);
        }
        ZonedDateTime local = now.atZone(zone);
        double hour = local.getHour() + local.getMinute() / 60.0 + local.getSecond() / 3600.0;

        double base = min + (max - min) * dayShape(hour);
        double weekend = 1 + WEEKEND_UPLIFT * weekendRamp(local);
        double noise = NOISE_AMPLITUDE * slotNoise(seed, local);

        long value = Math.round(base * weekend + noise);
        return (int) Math.clamp(value, min, max);
    }

    /** Seeded noise in [-1, 1], linearly interpolated between the two 15-minute slots around {@code local}. */
    private static double slotNoise(long seed, ZonedDateTime local) {
        double secondsOfDay = local.toLocalTime().toSecondOfDay() + local.getNano() / 1_000_000_000.0;
        double position = secondsOfDay / SECONDS_PER_SLOT;
        int slot = (int) Math.floor(position);
        double fraction = position - slot;
        double from = 2 * SeededHash.unit(SeededHash.mix(seed, slot)) - 1;
        double to = 2 * SeededHash.unit(SeededHash.mix(seed, (slot + 1) % SLOTS_PER_DAY)) - 1;
        return from + (to - from) * fraction;
    }

    /** The day shape in [0, 1]: 0 at the trough, 1 at the peak. */
    static double dayShape(double hour) {
        double x = TWO_PI * (hour - PEAK_HOUR) / 24.0;
        double raw = Math.cos(x) + SECOND_HARMONIC * Math.cos(2 * x + PHASE);
        double shape = (raw - RAW_LOW) / (RAW_HIGH - RAW_LOW);
        return Math.clamp(shape, 0.0, 1.0);
    }

    /** 0 before Friday 18:00, rising to 1 at Saturday 00:00, 1 on Saturday and Sunday. */
    private static double weekendRamp(ZonedDateTime local) {
        double hour = local.getHour() + local.getMinute() / 60.0;
        DayOfWeek day = local.getDayOfWeek();
        if (day == DayOfWeek.FRIDAY) {
            return Math.max(0.0, (hour - 18.0) / 6.0);
        }
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY ? 1.0 : 0.0;
    }
}
