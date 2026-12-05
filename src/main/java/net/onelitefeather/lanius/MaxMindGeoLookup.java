package net.onelitefeather.lanius;

import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.exception.GeoIp2Exception;
import com.maxmind.geoip2.model.AsnResponse;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Reads DB-IP Lite (or any MaxMind-compatible) country and ASN files locally. A file that cannot be read is
 * reported once through the warning sink and then ignored; the honeypot starts without it.
 */
final class MaxMindGeoLookup implements GeoLookup {

    private final @Nullable DatabaseReader country;
    private final @Nullable DatabaseReader asn;

    private MaxMindGeoLookup(@Nullable DatabaseReader country, @Nullable DatabaseReader asn) {
        this.country = country;
        this.asn = asn;
    }

    static GeoLookup open(@Nullable Path countryDb, @Nullable Path asnDb, Consumer<String> warnings) {
        DatabaseReader country = open(countryDb, "country", warnings);
        DatabaseReader asn = open(asnDb, "ASN", warnings);
        if (country == null && asn == null) {
            return GeoLookup.NONE;
        }
        return new MaxMindGeoLookup(country, asn);
    }

    private static @Nullable DatabaseReader open(@Nullable Path file, String kind, Consumer<String> warnings) {
        if (file == null) {
            return null;
        }
        try {
            return new DatabaseReader.Builder(file.toFile()).build();
        } catch (IOException | RuntimeException e) {
            warnings.accept("Geo " + kind + " database " + file + " cannot be read, starting without it: " + e.getMessage());
            return null;
        }
    }

    @Override
    public Geo lookup(InetAddress address) {
        String countryCode = null;
        Long asnNumber = null;
        String organisation = null;
        if (country != null) {
            countryCode = countryOf(address);
        }
        if (asn != null) {
            try {
                Optional<AsnResponse> response = asn.tryAsn(address);
                if (response.isPresent()) {
                    asnNumber = response.get().autonomousSystemNumber();
                    organisation = response.get().autonomousSystemOrganization();
                }
            } catch (IOException | GeoIp2Exception e) {
                // The record is unreadable: no ASN for this address.
            }
        }
        return new Geo(countryCode, asnNumber, organisation);
    }

    private String countryOf(InetAddress address) {
        try {
            return country.tryCountry(address)
                    .map(response -> response.country().isoCode())
                    .orElse(null);
        } catch (IOException | GeoIp2Exception e) {
            return null;
        }
    }
}
