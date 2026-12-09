package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LaniusConfigTest {

    @Test
    void emptyEnvironmentAppliesAllDefaults() {
        LaniusConfig config = LaniusConfig.from(Map.of());

        assertEquals("0.0.0.0", config.bindHost());
        assertEquals(25565, config.bindPort());
        assertEquals(20, config.maxPlayers());
        assertEquals(Duration.ofSeconds(60), config.idleTimeout());
        assertNull(config.geoCountryDb());
        assertNull(config.geoAsnDb());
        assertEquals(false, config.motd().toLowerCase().contains("onelitefeather"));
    }

    @Test
    void explicitValuesOverrideDefaults() {
        LaniusConfig config = LaniusConfig.from(Map.of(
                "LANIUS_BIND", "127.0.0.1:25570",
                "LANIUS_MOTD", "Hello",
                "LANIUS_MAX_PLAYERS", "5",
                "LANIUS_IDLE_TIMEOUT", "15",
                "LANIUS_GEO_COUNTRY_DB", "/opt/geo/country.mmdb",
                "LANIUS_GEO_ASN_DB", "/opt/geo/asn.mmdb"));

        assertEquals("127.0.0.1", config.bindHost());
        assertEquals(25570, config.bindPort());
        assertEquals("Hello", config.motd());
        assertEquals(5, config.maxPlayers());
        assertEquals(Duration.ofSeconds(15), config.idleTimeout());
        assertEquals(Path.of("/opt/geo/country.mmdb"), config.geoCountryDb());
        assertEquals(Path.of("/opt/geo/asn.mmdb"), config.geoAsnDb());
    }

    @Test
    void blankValuesCountAsUnset() {
        LaniusConfig config = LaniusConfig.from(Map.of("LANIUS_MAX_PLAYERS", "", "LANIUS_GEO_ASN_DB", " "));

        assertEquals(20, config.maxPlayers());
        assertNull(config.geoAsnDb());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "many", "1.5"})
    void invalidPlayerCapStopsTheStart(String value) {
        assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_MAX_PLAYERS", value)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "soon", "60s"})
    void invalidIdleTimeoutStopsTheStart(String value) {
        assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_IDLE_TIMEOUT", value)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0.0.0", "0.0.0.0:", "0.0.0.0:99999", "0.0.0.0:port"})
    void bindAddressWithoutValidPortStopsTheStart(String value) {
        assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_BIND", value)));
    }

    @Test
    void simulationDefaultsAreApplied() {
        LaniusConfig config = LaniusConfig.from(Map.of());

        assertTrue(config.simulation());
        assertEquals("Lanius", config.serverName());
        assertEquals(200, config.displayMaxPlayers());
        assertEquals(20, config.fakeMin());
        assertEquals(100, config.fakeMax());
        assertEquals(ZoneId.of("Europe/Berlin"), config.fakeZone());
        assertEquals(112, config.paperBuild());
        assertFalse(config.queryEnabled());
        assertEquals(25565, config.queryPort(), "the query port defaults to the game port");
    }

    @Test
    void simulationSwitchesAcceptOnOffTrueAndFalse() {
        assertFalse(LaniusConfig.from(Map.of("LANIUS_SIMULATION", "off")).simulation());
        assertFalse(LaniusConfig.from(Map.of("LANIUS_SIMULATION", "false")).simulation());
        assertTrue(LaniusConfig.from(Map.of("LANIUS_SIMULATION", "true")).simulation());
        assertTrue(LaniusConfig.from(Map.of("LANIUS_QUERY_ENABLED", "true")).queryEnabled());
    }

    @Test
    void queryPortDefaultsToTheGamePortAndCanBeSet() {
        LaniusConfig config = LaniusConfig.from(Map.of("LANIUS_BIND", "0.0.0.0:25600", "LANIUS_QUERY_PORT", "25601"));

        assertEquals(25600, config.bindPort());
        assertEquals(25601, config.queryPort());
        assertEquals(25600, LaniusConfig.from(Map.of("LANIUS_BIND", "0.0.0.0:25600")).queryPort());
    }

    @Test
    void simulationValuesOverrideDefaults() {
        LaniusConfig config = LaniusConfig.from(Map.of(
                "LANIUS_SERVER_NAME", "Brindlemoor",
                "LANIUS_DISPLAY_MAX_PLAYERS", "150",
                "LANIUS_FAKE_MIN", "10",
                "LANIUS_FAKE_MAX", "60",
                "LANIUS_FAKE_ZONE", "UTC",
                "LANIUS_FAKE_SEED", "42",
                "LANIUS_PAPER_BUILD", "1234"));

        assertEquals("Brindlemoor", config.serverName());
        assertEquals(150, config.displayMaxPlayers());
        assertEquals(10, config.fakeMin());
        assertEquals(60, config.fakeMax());
        assertEquals(ZoneId.of("UTC"), config.fakeZone());
        assertEquals(42L, config.fakeSeed());
        assertEquals(1234, config.paperBuild());
    }

    @Test
    void fakeMinimumAboveMaximumIsRefusedNamingTheVariables() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_FAKE_MIN", "50", "LANIUS_FAKE_MAX", "40")));

        assertTrue(error.getMessage().contains("LANIUS_FAKE_MIN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Europe/Atlantis", "berlin"})
    void unknownTimeZoneIsRefusedNamingTheVariable(String zone) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_FAKE_ZONE", zone)));

        assertTrue(error.getMessage().contains("LANIUS_FAKE_ZONE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"many", "1.5"})
    void nonIntegerFakeBoundIsRefusedNamingTheVariable(String value) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_FAKE_MAX", value)));

        assertTrue(error.getMessage().contains("LANIUS_FAKE_MAX"));
    }

    @Test
    void emptyServerNameIsRefusedNamingTheVariable() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_SERVER_NAME", "  ")));

        assertTrue(error.getMessage().contains("LANIUS_SERVER_NAME"));
    }

    @Test
    void invalidSwitchValueIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> LaniusConfig.from(Map.of("LANIUS_SIMULATION", "maybe")));
    }
}
