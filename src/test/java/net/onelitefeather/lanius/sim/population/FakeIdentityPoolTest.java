package net.onelitefeather.lanius.sim.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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

    private static long countRank(List<FakeIdentity> identities, Rank rank) {
        return identities.stream().filter(identity -> identity.rank() == rank).count();
    }

    private static List<String> names(FakeIdentityPool pool, int count) {
        return pool.all().stream().limit(count).map(FakeIdentity::name).toList();
    }
}
