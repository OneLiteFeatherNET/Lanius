package net.onelitefeather.lanius;

import org.jetbrains.annotations.Nullable;

/** Geo facts about an address. Each field is null when the database does not know it. */
record Geo(@Nullable String country, @Nullable Long asn, @Nullable String asOrganization) {

    static final Geo NONE = new Geo(null, null, null);

    String countryOrUnknown() {
        return country == null ? "unknown" : country;
    }
}
