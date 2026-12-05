package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BrandNormalizerTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void missingOrBlankBrandCountsAsNone(String raw) {
        assertEquals("none", BrandNormalizer.normalize(raw));
    }

    @ParameterizedTest
    @CsvSource({"Fabric,fabric", "  vanilla  ,vanilla", "lunarclient,lunarclient", "paper-1.21,paper-1.21", "my_brand.v2,my_brand.v2"})
    void knownBrandsAreLowerCasedTrimmedAndKept(String raw, String expected) {
        assertEquals(expected, BrandNormalizer.normalize(raw));
    }

    @Test
    void brandWithScriptTagCountsAsOther() {
        assertEquals("other", BrandNormalizer.normalize("<script>alert(1)</script>"));
    }

    @Test
    void brandLongerThan32CharactersCountsAsOther() {
        assertEquals("other", BrandNormalizer.normalize("a".repeat(33)));
    }

    @Test
    void brandOf32CharactersIsKept() {
        assertEquals("a".repeat(32), BrandNormalizer.normalize("a".repeat(32)));
    }
}
