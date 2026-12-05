package net.onelitefeather.lanius;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/** Configuration read from environment variables. Parsing takes a map so tests never touch the process environment. */
record LaniusConfig(
        String bindHost,
        int bindPort,
        String motd,
        int maxPlayers,
        Duration idleTimeout,
        @Nullable Path geoCountryDb,
        @Nullable Path geoAsnDb) {

    static final String DEFAULT_MOTD = "Welcome to our server";
    static final int DEFAULT_PORT = 25565;
    static final int DEFAULT_MAX_PLAYERS = 20;
    static final int DEFAULT_IDLE_SECONDS = 60;

    LaniusConfig {
        if (maxPlayers < 0) {
            throw new IllegalArgumentException("LANIUS_MAX_PLAYERS must not be negative: " + maxPlayers);
        }
        if (idleTimeout == null || idleTimeout.isZero() || idleTimeout.isNegative()) {
            throw new IllegalArgumentException("LANIUS_IDLE_TIMEOUT must be a positive number of seconds");
        }
    }

    static LaniusConfig from(Map<String, String> env) {
        String bind = value(env, "LANIUS_BIND", "0.0.0.0:" + DEFAULT_PORT);
        int colon = bind.lastIndexOf(':');
        if (colon <= 0) {
            throw new IllegalArgumentException("LANIUS_BIND must be host:port, got: " + bind);
        }
        int port = parsePort(bind.substring(colon + 1), bind);
        return new LaniusConfig(
                bind.substring(0, colon),
                port,
                value(env, "LANIUS_MOTD", DEFAULT_MOTD),
                parseInt(env, "LANIUS_MAX_PLAYERS", DEFAULT_MAX_PLAYERS),
                Duration.ofSeconds(parseInt(env, "LANIUS_IDLE_TIMEOUT", DEFAULT_IDLE_SECONDS)),
                path(env, "LANIUS_GEO_COUNTRY_DB"),
                path(env, "LANIUS_GEO_ASN_DB"));
    }

    private static int parsePort(String text, String bind) {
        try {
            int port = Integer.parseInt(text);
            if (port < 1 || port > 65_535) {
                throw new IllegalArgumentException("LANIUS_BIND port out of range: " + bind);
            }
            return port;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("LANIUS_BIND needs a numeric port: " + bind, e);
        }
    }

    private static int parseInt(Map<String, String> env, String key, int fallback) {
        String text = value(env, key, null);
        if (text == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be an integer, got: " + text, e);
        }
    }

    private static @Nullable Path path(Map<String, String> env, String key) {
        String text = value(env, key, null);
        return text == null ? null : Path.of(text);
    }

    /** Unset and blank values both count as absent. */
    private static @Nullable String value(Map<String, String> env, String key, @Nullable String fallback) {
        String text = env.get(key);
        if (text == null || text.isBlank()) {
            return fallback;
        }
        return text.strip();
    }
}
