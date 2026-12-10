package net.onelitefeather.lanius.sim.population;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The countdown lines before a restart. A line is due once its moment has passed, it was not passed before this
 * process started, and it has not been sent for that date yet. A process that starts inside the countdown therefore
 * announces only the thresholds still ahead of it.
 */
public final class RestartCountdown {

    /** Seconds before the restart at which a line is due: 15, 5 and 1 minutes, then 10 down to 1 second. */
    static final List<Long> THRESHOLDS = List.of(900L, 300L, 60L, 10L, 9L, 8L, 7L, 6L, 5L, 4L, 3L, 2L, 1L);

    private final Restart restart;
    private final Instant startedAt;
    private final Set<String> announced = new HashSet<>();

    public RestartCountdown(Restart restart, Instant startedAt) {
        this.restart = restart;
        this.startedAt = startedAt;
    }

    /** The lines that are due at {@code now} for the next restart, each returned once; empty when none is due. */
    public List<String> due(Instant now) {
        List<String> lines = new ArrayList<>();
        Optional<Instant> next = restart.nextAfter(now);
        if (next.isEmpty()) {
            return lines;
        }
        LocalDate date = restart.dateOf(next.get());
        for (long seconds : THRESHOLDS) {
            Instant moment = next.get().minusSeconds(seconds);
            String key = date + ":" + seconds;
            if (!moment.isAfter(now) && moment.isAfter(startedAt) && announced.add(key)) {
                lines.add(text(seconds));
            }
        }
        return lines;
    }

    /** The line of a threshold, in German and English. */
    static String text(long seconds) {
        if (seconds >= 60) {
            long minutes = seconds / 60;
            return minutes == 1
                    ? "Server-Neustart in 1 Minute / Server restart in 1 minute."
                    : "Server-Neustart in " + minutes + " Minuten / Server restart in " + minutes + " minutes.";
        }
        return seconds == 1
                ? "Server-Neustart in 1 Sekunde / Server restart in 1 second."
                : "Server-Neustart in " + seconds + " Sekunden / Server restart in " + seconds + " seconds.";
    }
}
