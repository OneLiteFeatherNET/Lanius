package net.onelitefeather.lanius;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Public-safe form of the client brand used as a metric value. */
final class BrandNormalizer {

    private static final int MAX_LENGTH = 32;

    private BrandNormalizer() {
    }

    static String normalize(@Nullable String raw) {
        if (raw == null) {
            return "none";
        }
        String brand = raw.strip().toLowerCase(Locale.ROOT);
        if (brand.isEmpty()) {
            return "none";
        }
        if (brand.length() > MAX_LENGTH || !brand.matches("[a-z0-9._-]+")) {
            return "other";
        }
        return brand;
    }
}
