package net.onelitefeather.lanius;

import java.time.Duration;

/** Shutdown order: stop taking connections and close their sessions, then flush the telemetry. */
final class Lifecycle {

    static final Duration FLUSH_TIMEOUT = Duration.ofSeconds(10);

    private Lifecycle() {
    }

    static void shutdown(Runnable stopServer, Telemetry telemetry) {
        try {
            stopServer.run();
        } finally {
            telemetry.flush(FLUSH_TIMEOUT);
        }
    }
}
