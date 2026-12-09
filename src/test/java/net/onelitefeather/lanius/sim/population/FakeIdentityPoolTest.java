package net.onelitefeather.lanius.sim.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class FakeIdentityPoolTest {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    @Test
    void staffTeamHasOneOwnerTwoAdminsFourModsAndThreeSupporters() {
        FakeIdentityPool pool = new FakeIdentityPool(1L, 1000);

        List<FakeIdentity> staff = pool.staff();

        assertEquals(10, staff.size());
        assertEquals(1, countRank(staff, Rank.OWNER));
        assertEquals(2, countRank(staff, Rank.ADMIN));
        assertEquals(4, countRank(staff, Rank.MOD));
        assertEquals(3, countRank(staff, Rank.SUPPORTER));
        assertTrue(staff.stream().allMatch(identity -> identity.rank().staff()), "staff() holds non-staff ranks");
    }

    @Test
    void everyGeneratedNameMatchesTheNamePattern() {
        FakeIdentityPool pool = new FakeIdentityPool(1L, 1000);

        for (FakeIdentity identity : pool.all()) {
            assertTrue(NAME.matcher(identity.name()).matches(), "invalid name: " + identity.name());
        }
    }

    @Test
    void namesOfAThousandIdentitiesAreUniqueIgnoringCase() {
        FakeIdentityPool pool = new FakeIdentityPool(1L, 1000);

        Set<String> lowerCase = pool.all().stream()
                .map(identity -> identity.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        assertEquals(1000, pool.all().size());
        assertEquals(1000, lowerCase.size());
    }

    @Test
    void sameSeedGivesTheSameFirstHundredNames() {
        List<String> first = names(new FakeIdentityPool(99L, 200), 100);
        List<String> second = names(new FakeIdentityPool(99L, 200), 100);

        assertEquals(first, second);
    }

    @Test
    void differentSeedGivesADifferentList() {
        List<String> first = names(new FakeIdentityPool(99L, 200), 100);
        List<String> other = names(new FakeIdentityPool(100L, 200), 100);

        assertNotEquals(first, other);
    }

    @Test
    void uuidIsTheOfflinePlayerUuidOfTheName() {
        FakeIdentityPool pool = new FakeIdentityPool(5L, 50);

        for (FakeIdentity identity : pool.all()) {
            UUID expected = UUID.nameUUIDFromBytes(("OfflinePlayer:" + identity.name()).getBytes(
                    java.nio.charset.StandardCharsets.UTF_8));
            assertEquals(expected, identity.uuid(), "uuid of " + identity.name());
        }
    }

    @Test
    void everySkinIsAnIndexIntoTheDefaultSkins() {
        FakeIdentityPool pool = new FakeIdentityPool(5L, 300);

        assertEquals(9, FakeIdentity.DEFAULT_SKINS.size());
        for (FakeIdentity identity : pool.all()) {
            assertTrue(identity.skin() >= 0 && identity.skin() < FakeIdentity.DEFAULT_SKINS.size(),
                    "skin of " + identity.name() + " is " + identity.skin());
        }
    }

    @Test
    void identityRejectsANameOutsideThePattern() {
        UUID uuid = FakeIdentity.offlineUuid("bad-name");

        assertThrows(IllegalArgumentException.class, () -> new FakeIdentity("bad-name", uuid, 0, Rank.PLAYER));
    }

    @Test
    void byNameFindsAnIdentityIgnoringCase() {
        FakeIdentityPool pool = new FakeIdentityPool(5L, 50);
        FakeIdentity first = pool.all().getFirst();

        assertEquals(first, pool.byName(first.name().toUpperCase(Locale.ROOT)));
    }

    @Test
    void byNameReturnsNullForAnUnknownName() {
        FakeIdentityPool pool = new FakeIdentityPool(5L, 50);

        assertNull(pool.byName("NoSuchPlayer_Here"));
    }

    @Test
    void aboutEightPercentOfTheNonStaffAreVipOrMvp() {
        FakeIdentityPool pool = new FakeIdentityPool(3L, 1000);

        long special = pool.all().stream()
                .filter(identity -> identity.rank() == Rank.VIP || identity.rank() == Rank.MVP)
                .count();

        double share = special / 990.0;
        assertTrue(share >= 0.07 && share <= 0.09, "share of VIP and MVP was " + share);
    }

    @Test
    void poolSmallerThanTheStaffTeamIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new FakeIdentityPool(1L, 9));
    }

    @Test
    void repeatCapIsAtLeastFourAndIsEightyNamesPerUseForLargerPools() {
        assertEquals(4, FakeIdentityPool.maxUses(100));
        assertEquals(6, FakeIdentityPool.maxUses(500));
    }

    /**
     * Splits each name into its letter runs (digits, underscores and CamelCase boundaries separate them)
     * and counts every run that is an entry of the word lists. Affixes such as xX, TTV or Playz are not in the lists.
     */
    @Test
    void noWordListEntryIsUsedMoreThanTheRepeatCapInAFiveHundredNamePool() {
        List<String> names = names(new FakeIdentityPool(20261209L, 500), 500);
        Set<String> contentWords = contentWords();
        Map<String, Integer> uses = new HashMap<>();
        for (String name : names) {
            for (String part : letterRuns(name)) {
                if (contentWords.contains(part)) {
                    uses.merge(part, 1, Integer::sum);
                }
            }
        }
        int cap = FakeIdentityPool.maxUses(500);

        for (Map.Entry<String, Integer> entry : uses.entrySet()) {
            assertTrue(entry.getValue() <= cap,
                    "word '" + entry.getKey() + "' is used " + entry.getValue() + " times, cap is " + cap);
        }
    }

    /** Reserved names are a private list; this checks the well-known ones the list must contain. */
    @Test
    void noNameOfAFiveHundredNamePoolContainsAReservedName() {
        List<String> names = names(new FakeIdentityPool(20261209L, 500), 500);
        List<String> reserved = List.of("notch", "jeb_", "dinnerbone", "dream", "technoblade", "tommyinnit",
                "herobrine", "grumm", "gronkh", "paluten", "rewinside", "stegi", "zombey", "palle", "dner",
                "taddl", "ardy", "minecraft", "mojang", "admin", "owner", "moderator", "console", "server");

        for (String name : names) {
            String lower = name.toLowerCase(Locale.ROOT);
            for (String word : reserved) {
                assertFalse(lower.contains(word), "name " + name + " contains reserved '" + word + "'");
            }
        }
    }

    /**
     * Counts the name families a 500-name pool shows: underscore, birth year 1990-2012, xX prefix,
     * no digit at all, and CamelCase. Each family must appear at least once for the seed.
     */
    @Test
    void fiveHundredNamePoolShowsAtLeastFiveNamePatternFamilies() {
        List<String> names = names(new FakeIdentityPool(20261209L, 500), 500);
        Map<String, Predicate<String>> families = new LinkedHashMap<>();
        families.put("underscore", name -> name.contains("_"));
        families.put("birth year 1990-2012", name -> name.matches(".*(199\\d|200\\d|201[0-2])$"));
        families.put("xX prefix", name -> name.startsWith("xX"));
        families.put("no digit", name -> name.chars().noneMatch(Character::isDigit));
        families.put("CamelCase", name -> name.matches(".*[a-z][A-Z].*"));

        List<String> present = families.entrySet().stream()
                .filter(family -> names.stream().anyMatch(family.getValue()))
                .map(Map.Entry::getKey)
                .toList();

        assertTrue(present.size() >= 5, "name families present: " + present);
    }

    private static long countRank(List<FakeIdentity> identities, Rank rank) {
        return identities.stream().filter(identity -> identity.rank() == rank).count();
    }

    private static List<String> names(FakeIdentityPool pool, int count) {
        return pool.all().stream().limit(count).map(FakeIdentity::name).toList();
    }

    private static Set<String> contentWords() {
        return Stream.of(FakeIdentityPool.FIRST_NAMES, FakeIdentityPool.WORDS, FakeIdentityPool.COLORS)
                .flatMap(Arrays::stream)
                .map(word -> word.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private static List<String> letterRuns(String name) {
        String spaced = name.replaceAll("([a-z])([A-Z])", "$1 $2").replaceAll("([A-Z])([A-Z][a-z])", "$1 $2");
        return Arrays.stream(spaced.split("[^A-Za-z]+"))
                .filter(run -> !run.isEmpty())
                .map(run -> run.toLowerCase(Locale.ROOT))
                .toList();
    }
}
