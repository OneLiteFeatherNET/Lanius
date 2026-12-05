package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoLookupTest {

    private static final Path COUNTRY_DB = Path.of("src/test/resources/geo/GeoIP2-Country-Test.mmdb");
    private static final Path ASN_DB = Path.of("src/test/resources/geo/GeoLite2-ASN-Test.mmdb");

    @Test
    void noDatabaseConfiguredAddsNoGeoDataAtAll() throws Exception {
        GeoLookup lookup = MaxMindGeoLookup.open(null, null, new ArrayList<>()::add);

        Geo geo = lookup.lookup(address("81.2.69.142"));

        assertNull(geo.country());
        assertNull(geo.asn());
        assertNull(geo.asOrganization());
    }

    @Test
    void countryDatabaseGivesTheUpperCaseCountryOfAKnownAddress() throws Exception {
        GeoLookup lookup = MaxMindGeoLookup.open(COUNTRY_DB, null, new ArrayList<>()::add);

        assertEquals("GB", lookup.lookup(address("81.2.69.142")).country());
    }

    @Test
    void addressOutsideTheCountryDatabaseHasNoCountry() throws Exception {
        GeoLookup lookup = MaxMindGeoLookup.open(COUNTRY_DB, null, new ArrayList<>()::add);

        assertNull(lookup.lookup(address("10.0.0.1")).country());
    }

    @Test
    void asnDatabaseGivesNumberAndOrganisationOfAKnownAddress() throws Exception {
        GeoLookup lookup = MaxMindGeoLookup.open(null, ASN_DB, new ArrayList<>()::add);

        Geo geo = lookup.lookup(address("1.128.0.0"));

        assertEquals(1221L, geo.asn());
        assertTrue(geo.asOrganization().contains("Telstra"), geo.asOrganization());
    }

    @Test
    void missingDatabaseFileStartsWithoutGeoAndWarns(@TempDir Path dir) throws Exception {
        List<String> warnings = new ArrayList<>();

        GeoLookup lookup = MaxMindGeoLookup.open(dir.resolve("missing.mmdb"), null, warnings::add);

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("missing.mmdb"), warnings.get(0));
        assertNull(lookup.lookup(address("81.2.69.142")).country());
    }

    @Test
    void corruptDatabaseFileStartsWithoutGeoAndWarns(@TempDir Path dir) throws Exception {
        Path corrupt = dir.resolve("corrupt.mmdb");
        Files.writeString(corrupt, "this is not a MaxMind database");
        List<String> warnings = new ArrayList<>();

        GeoLookup lookup = MaxMindGeoLookup.open(corrupt, null, warnings::add);

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("corrupt.mmdb"), warnings.get(0));
        assertNull(lookup.lookup(address("81.2.69.142")).country());
    }

    private static InetAddress address(String text) throws Exception {
        return InetAddress.getByName(text);
    }
}
