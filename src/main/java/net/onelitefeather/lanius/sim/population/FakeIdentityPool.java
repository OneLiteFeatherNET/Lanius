package net.onelitefeather.lanius.sim.population;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The seeded identities of the simulated network: a fixed staff team, then players, VIPs and MVPs.
 * The same seed always gives the same identities.
 */
public final class FakeIdentityPool {

    private static final int MIN_NAME = 3;
    private static final int MAX_NAME = 16;
    private static final double SPECIAL_SHARE = 0.08;
    private static final List<Rank> STAFF_TEAM = List.of(
            Rank.OWNER,
            Rank.ADMIN, Rank.ADMIN,
            Rank.MOD, Rank.MOD, Rank.MOD, Rank.MOD,
            Rank.SUPPORTER, Rank.SUPPORTER, Rank.SUPPORTER);

    private static final String[] WORDS = {
        "Moon", "Fox", "Maple", "Storm", "Hazel", "Nova", "Ember", "Frost", "Lunar", "Quill",
        "Byte", "Tiger", "Raven", "Sable", "Kiwi", "Otter", "Blaze", "Echo", "Drift", "Mango",
        "Pine", "Velvet", "Comet", "Rust", "Glimmer", "Nimbus", "Tundra", "Basil", "Fuchs", "Wolke",
        "Hase", "Kuchen", "Lotte", "Felix", "Pauli", "Ole", "Nico", "Mika", "Jonas", "Lena",
        "Tom", "Sunny", "Crafty", "Pixel", "Cookie", "Bruno"
    };

    private final List<FakeIdentity> all;
    private final List<FakeIdentity> staff;
    private final Map<String, FakeIdentity> byLowerName;

    public FakeIdentityPool(long seed, int size) {
        if (size < STAFF_TEAM.size()) {
            throw new IllegalArgumentException("pool size " + size + " is smaller than the staff team");
        }
        Random random = new Random(seed);
        Set<String> used = new HashSet<>();
        List<FakeIdentity> identities = new ArrayList<>(size);

        for (Rank rank : STAFF_TEAM) {
            identities.add(newIdentity(random, used, rank));
        }

        int rest = size - STAFF_TEAM.size();
        List<Rank> ranks = new ArrayList<>(rest);
        int special = (int) Math.round(rest * SPECIAL_SHARE);
        for (int i = 0; i < rest; i++) {
            if (i < special) {
                ranks.add(i % 3 == 0 ? Rank.MVP : Rank.VIP);
            } else {
                ranks.add(Rank.PLAYER);
            }
        }
        Collections.shuffle(ranks, random);
        for (Rank rank : ranks) {
            identities.add(newIdentity(random, used, rank));
        }

        this.all = List.copyOf(identities);
        this.staff = all.stream().filter(identity -> identity.rank().staff()).toList();
        Map<String, FakeIdentity> index = new HashMap<>();
        for (FakeIdentity identity : all) {
            index.put(identity.name().toLowerCase(Locale.ROOT), identity);
        }
        this.byLowerName = Map.copyOf(index);
    }

    public List<FakeIdentity> all() {
        return all;
    }

    public List<FakeIdentity> staff() {
        return staff;
    }

    /** The identity with this name, ignoring case, or null. */
    public FakeIdentity byName(String name) {
        if (name == null) {
            return null;
        }
        return byLowerName.get(name.toLowerCase(Locale.ROOT));
    }

    private static FakeIdentity newIdentity(Random random, Set<String> used, Rank rank) {
        String name = newName(random, used);
        int skin = random.nextInt(FakeIdentity.DEFAULT_SKINS.size());
        return FakeIdentity.of(name, skin, rank);
    }

    private static String newName(Random random, Set<String> used) {
        while (true) {
            String candidate = candidate(random);
            if (candidate.length() < MIN_NAME || candidate.length() > MAX_NAME) {
                continue;
            }
            if (used.add(candidate.toLowerCase(Locale.ROOT))) {
                return candidate;
            }
        }
    }

    private static String candidate(Random random) {
        String first = WORDS[random.nextInt(WORDS.length)];
        String second = WORDS[random.nextInt(WORDS.length)];
        return switch (random.nextInt(10)) {
            case 0, 1, 2, 3 -> first + second + random.nextInt(100);
            case 4, 5 -> first + "_" + second;
            case 6 -> first + "_" + random.nextInt(1000);
            case 7, 8 -> first + random.nextInt(100);
            default -> "xX" + first + random.nextInt(100) + "Xx";
        };
    }
}
