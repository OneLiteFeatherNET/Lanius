package net.onelitefeather.lanius;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandNormalizerTest {

    @ParameterizedTest(name = "\"{0}\" is counted as \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "op steve|op",
            "/op steve|op",
            "Minecraft:OP steve|op",
            "/minecraft:op|op",
            "rl|rl",
            "/PL|pl",
            "plugins|plugins",
            "xploit-kit run|other",
            "gamemode creative|gamemode",
            "lpx|other",
            "|other",
            "   |other"
    })
    void commandIsReducedToAllowlistedName(String text, String expected) {
        assertEquals(expected, CommandNormalizer.normalize(text));
    }

    @ParameterizedTest(name = "\"{0}\" has the name \"{1}\"")
    @CsvSource(delimiter = '|', value = {
            "login secret|login",
            "/Minecraft:LOGIN secret|login",
            "/l secret|l",
            "reg a b|reg"
    })
    void nameIsExtractedWithoutAllowlist(String text, String expected) {
        assertEquals(expected, CommandNormalizer.name(text));
    }
}
