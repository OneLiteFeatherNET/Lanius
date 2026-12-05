package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
