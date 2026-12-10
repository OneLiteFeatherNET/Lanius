package net.onelitefeather.lanius;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.Map;

/** Configuration read from environment variables. Parsing takes a map so tests never touch the process environment. */
record LaniusConfig(
        String bindHost,
        int bindPort,
        String motd,
        int maxPlayers,
        Duration idleTimeout,
        @Nullable Path geoCountryDb,
        @Nullable Path geoAsnDb,
        boolean simulation,
        String serverName,
        int displayMaxPlayers,
        int fakeMin,
        int fakeMax,
        ZoneId fakeZone,
        long fakeSeed,
        int paperBuild,
        boolean queryEnabled,
        int queryPort,
        @Nullable LocalTime restartAt) {

    static final String DEFAULT_MOTD = "Welcome to our server";
    static final int DEFAULT_PORT = 25565;
    static final int DEFAULT_MAX_PLAYERS = 20;
    static final int DEFAULT_IDLE_SECONDS = 60;
    static final String DEFAULT_SERVER_NAME = "Lanius";
    static final int DEFAULT_DISPLAY_MAX_PLAYERS = 200;
    static final int DEFAULT_FAKE_MIN = 20;
    static final int DEFAULT_FAKE_MAX = 100;
    static final String DEFAULT_FAKE_ZONE = "Europe/Berlin";
    static final long DEFAULT_FAKE_SEED = 0x4C414E49_55530001L;
    static final int DEFAULT_PAPER_BUILD = 112;
    static final String DEFAULT_RESTART_AT = "04:00";
    private static final DateTimeFormatter RESTART_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);

    LaniusConfig {
        if (maxPlayers < 0) {
            throw new IllegalArgumentException("LANIUS_MAX_PLAYERS must not be negative: " + maxPlayers);
        }
        if (idleTimeout == null || idleTimeout.isZero() || idleTimeout.isNegative()) {
            throw new IllegalArgumentException("LANIUS_IDLE_TIMEOUT must be a positive number of seconds");
        }
        if (displayMaxPlayers < 0) {
            throw new IllegalArgumentException("LANIUS_DISPLAY_MAX_PLAYERS must not be negative: " + displayMaxPlayers);
        }
        if (fakeMin < 0 || fakeMin > fakeMax) {
            throw new IllegalArgumentException("LANIUS_FAKE_MIN must be between 0 and LANIUS_FAKE_MAX, got "
                    + fakeMin + " and " + fakeMax);
        }
        if (paperBuild <= 0) {
            throw new IllegalArgumentException("LANIUS_PAPER_BUILD must be positive: " + paperBuild);
        }
        if (queryPort < 1 || queryPort > 65_535) {
            throw new IllegalArgumentException("LANIUS_QUERY_PORT out of range: " + queryPort);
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
                path(env, "LANIUS_GEO_ASN_DB"),
                flag(env, "LANIUS_SIMULATION", true),
                serverName(env),
                parseInt(env, "LANIUS_DISPLAY_MAX_PLAYERS", DEFAULT_DISPLAY_MAX_PLAYERS),
                parseInt(env, "LANIUS_FAKE_MIN", DEFAULT_FAKE_MIN),
                parseInt(env, "LANIUS_FAKE_MAX", DEFAULT_FAKE_MAX),
                zone(value(env, "LANIUS_FAKE_ZONE", DEFAULT_FAKE_ZONE)),
                parseLong(env, "LANIUS_FAKE_SEED", DEFAULT_FAKE_SEED),
                parseInt(env, "LANIUS_PAPER_BUILD", DEFAULT_PAPER_BUILD),
                flag(env, "LANIUS_QUERY_ENABLED", false),
                parseInt(env, "LANIUS_QUERY_PORT", port),
                restartAt(env));
    }

    /** Unset means 04:00; present but empty disables the daily restart; anything but HH:mm is refused. */
    private static @Nullable LocalTime restartAt(Map<String, String> env) {
        String text = env.get("LANIUS_RESTART_AT");
        if (text == null) {
            return LocalTime.parse(DEFAULT_RESTART_AT, RESTART_FORMAT);
        }
        if (text.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(text.strip(), RESTART_FORMAT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("LANIUS_RESTART_AT must be a local time HH:mm, got: " + text, e);
        }
    }

    /** Unset means the default; a value that is present but blank is refused, because the name is shown to visitors. */
    private static String serverName(Map<String, String> env) {
        String text = env.get("LANIUS_SERVER_NAME");
        if (text != null && text.isBlank()) {
            throw new IllegalArgumentException("LANIUS_SERVER_NAME must not be empty");
        }
        return value(env, "LANIUS_SERVER_NAME", DEFAULT_SERVER_NAME);
    }

    private static boolean flag(Map<String, String> env, String key, boolean fallback) {
        String text = value(env, key, null);
        if (text == null) {
            return fallback;
        }
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "true", "on", "yes" -> true;
            case "false", "off", "no" -> false;
            default -> throw new IllegalArgumentException(key + " must be true or false, got: " + text);
        };
    }

    private static ZoneId zone(String text) {
        try {
            return ZoneId.of(text);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("LANIUS_FAKE_ZONE is not a known time zone: " + text, e);
        }
    }

    private static long parseLong(Map<String, String> env, String key, long fallback) {
        String text = value(env, key, null);
        if (text == null) {
            return fallback;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be an integer, got: " + text, e);
        }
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
