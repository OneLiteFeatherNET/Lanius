package net.onelitefeather.lanius.sim.population;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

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

    /** Accepted name shape. Names are built from these lists, digits and the affixes below. */
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    /** At least this many uses of one word-list entry are allowed in any pool. */
    private static final int MIN_REPEAT_CAP = 4;
    /** One extra allowed use of a word-list entry for every this many identities in the pool. */
    private static final int IDENTITIES_PER_REPEAT = 80;
    /** Lower-cased fragments that may not appear anywhere in a fake name: real players, streamers, staff roles. */
    private static final Set<String> RESERVED = Set.of(
            "notch", "jeb_", "dinnerbone", "dream", "technoblade", "tommyinnit", "ninja", "herobrine",
            "grumm", "gronkh", "paluten", "rewinside", "stegi", "zombey", "palle", "germanletsplay",
            "dner", "taddl", "ardy", "letsplay", "minecraft", "mojang", "admin", "owner", "moderator",
            "console", "server");

    /** First names, German, Austrian and Swiss style first, then international. */
    static final String[] FIRST_NAMES = {
        "Lukas", "Jonas", "Leon", "Finn", "Felix", "Paul", "Max", "Ben", "Tim", "Jan", "Luca", "Noah",
        "Elias", "Emil", "Anton", "Julian", "Niklas", "Lenny", "Mika", "Moritz", "Jakob", "Johannes",
        "Simon", "Erik", "Oskar", "Theo", "Fabian", "Samuel", "Matteo", "Benni", "Kevin", "Dennis",
        "Marvin", "Nico", "Lars", "Hannes", "Jannik", "Tobi", "Basti", "Robin", "Kai", "Mats", "Ole",
        "Henrik", "Konstantin", "Pauli", "Janik", "Yannik", "Rico", "Enrico", "Dominik", "Sebastian",
        "Florian", "Bastian", "Christian", "Stefan", "Jens", "Torben", "Malte", "Joel", "Jamie", "Luis",
        "Emre", "Kaan", "Arda", "Adrian", "Lennart", "Hendrik", "Lasse", "Till", "Ruben", "Gabriel",
        "Karl", "Otto", "Rudi", "Hanno", "Bjarne", "Ingo", "Rolf", "Benedikt", "Kilian", "Julius",
        "Arno", "Fynn", "Jesper",
        "Mia", "Emma", "Hanna", "Lea", "Lena", "Sophie", "Mila", "Emily", "Lina", "Marie", "Lilly",
        "Clara", "Nele", "Ida", "Greta", "Leni", "Frieda", "Johanna", "Paula", "Lisa", "Amelie", "Sarah",
        "Julia", "Jule", "Zoe", "Ronja", "Anni", "Fenja", "Tilda", "Liv", "Svea", "Nora", "Rieke", "Katja",
        "Yara", "Jasmin", "Melina", "Nina", "Sina", "Vanessa", "Chiara", "Lotte", "Pia", "Elisa", "Helena",
        "Franziska", "Jana", "Kira", "Leonie", "Emilia", "Ella", "Antonia", "Luisa", "Vivi", "Marla", "Lia",
        "Nika", "Tessa", "Ayla", "Selma", "Elif", "Zeynep", "Aylin", "Mira",
        "Liam", "Oliver", "Mason", "Ethan", "Lucas", "Diego", "Carlos", "Aria", "Yuki", "Hiro", "Ravi",
        "Arjun", "Omar", "Zara", "Nia", "Ayo", "Ivan", "Sven", "Pierre", "Louis", "Hugo", "Jules", "Enzo",
        "Marco", "Giulia", "Elena", "Olaf", "Ezra", "Rafael", "Noel", "Kenji", "Mei", "Hana", "Aiko",
        "Ayumi", "Harper", "Lola", "Ivy", "Luna", "Stella", "Maya", "Jay", "Ace", "Jin", "Ryo", "Kofi",
        "Idris", "Tobias", "Oscar", "Sami", "Ilias", "Nils"
    };

    /** Nouns, adjectives and gamer words, German and English. */
    static final String[] WORDS = {
        // nature and weather
        "Storm", "Wolf", "Pixel", "Blaze", "Frost", "Phantom", "Hunter", "Raider", "Falke", "Drache", "Eule",
        "Kater", "Luchs", "Pilz", "Wolke", "Mond", "Stern", "Funke", "Glut", "Zauber", "Schatten", "Feuer",
        "Eis", "Nebel", "Donner", "Sturm", "Ahorn", "Kiefer", "Moos", "Wald", "Fluss", "Sonne", "Regen",
        "Schnee", "Baer", "Hase", "Igel", "Otter", "Fuchs", "Dachs", "Kiwi", "Panda", "Koala", "Tiger",
        "Raven", "Sable", "Tundra", "Pine", "Maple", "Hazel", "Cloud", "Pebble", "Cactus", "Dawn", "Dusk",
        "Aurora", "Polar", "Arctic", "Lava", "Ruby", "Onyx", "Jade", "Opal", "Yeti", "Dino", "Pinguin",
        "Cobra", "Viper", "Gewitter", "Hagel", "Dorn", "Eiche", "Lichtung", "Krater", "Welle", "Fels",
        "Sand", "Koralle", "Delfin", "Falter", "Biber", "Marder", "Hirsch", "Adler",
        // food and sweets
        "Mango", "Banane", "Tofu", "Nudel", "Pizza", "Waffel", "Honig", "Zimt", "Ingwer", "Minze", "Kakao",
        "Muffin", "Bagel", "Latte", "Espresso", "Bonbon", "Keks", "Kuchen", "Schoko", "Basil", "Lemon",
        "Cookie", "Sprinkle", "Pudding", "Nougat",
        // adjectives and moods
        "Lunar", "Solar", "Nova", "Turbo", "Mega", "Ultra", "Crazy", "Lazy", "Sleepy", "Chill", "Cosmic",
        "Epic", "Happy", "Grumpy", "Fluffy", "Crispy", "Sunny", "Dusty", "Misty", "Silent", "Swift", "Brave",
        "Wild", "Cool", "Sneaky", "Crafty", "Lucky", "Silver", "Golden", "Crimson", "Rusty", "Velvet",
        "Comet", "Ember", "Echo", "Drift", "Quill", "Byte", "Glimmer", "Nimbus", "Vortex", "Zenith", "Apex",
        "Oasis", "Lagoon", "Sunset", "Rush", "Combo", "Speed",
        // gamer and fantasy
        "Creeper", "Redstone", "Diamant", "Kristall", "Portal", "Quest", "Raid", "Clan", "Legend", "Boss",
        "Sniper", "Tank", "Medic", "Ghost", "Rocket", "Joker", "Gnom", "Zwerg", "Riese", "Ritter", "Magier",
        "Ork", "Schmied", "Bogen", "Schwert", "Schild", "Rune", "Nexus", "Samurai", "Ronin", "Tanuki",
        "Ruin", "Shard", "Pilot", "Ranger", "Paladin", "Knappe", "Gilde", "Turm", "Burg", "Krieger",
        "Wanderer", "Dunkel", "Licht", "Nacht", "Tag", "Rabe"
    };

    /** Colours, in German, used as the first part of CamelCase names such as Blauwolf. */
    static final String[] COLORS = {
        "Rot", "Blau", "Gruen", "Gelb", "Lila", "Schwarz", "Orange", "Rosa", "Grau", "Braun", "Silber", "Gold",
        "Mint", "Azur", "Magenta", "Oliv", "Pink", "Tuerkis"
    };

    /** Affixes, not counted against the repeat cap. */
    private static final String[] PREFIXES = {"", "", "xX", "TTV", "Mr", "its", "z", "Lil"};
    private static final String[] SUFFIXES = {"", "", "Xx", "HD", "Playz", "YT", "_DE", "_04", "_TV", "69", "123"};
    private static final String[] TAGS = {"DE", "HD", "YT", "04", "TV", "Gaming", "Playz", "Live"};

    private final List<FakeIdentity> all;
    private final List<FakeIdentity> staff;
    private final Map<String, FakeIdentity> byLowerName;

    public FakeIdentityPool(long seed, int size) {
        if (size < STAFF_TEAM.size()) {
            throw new IllegalArgumentException("pool size " + size + " is smaller than the staff team");
        }
        Random random = new Random(seed);
        Set<String> used = new HashSet<>();
        Map<String, Integer> uses = new HashMap<>();
        int cap = maxUses(size);
        List<FakeIdentity> identities = new ArrayList<>(size);

        for (Rank rank : STAFF_TEAM) {
            identities.add(newIdentity(random, used, uses, cap, rank));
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
            identities.add(newIdentity(random, used, uses, cap, rank));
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

    /** Most uses of one word-list entry in a pool of this size. */
    static int maxUses(int size) {
        return Math.max(MIN_REPEAT_CAP, size / IDENTITIES_PER_REPEAT);
    }

    private static FakeIdentity newIdentity(Random random, Set<String> used, Map<String, Integer> uses, int cap,
            Rank rank) {
        String name = newName(random, used, uses, cap);
        int skin = random.nextInt(FakeIdentity.DEFAULT_SKINS.size());
        return FakeIdentity.of(name, skin, rank);
    }

    /**
     * Draws candidates until one is a valid, unused, unreserved name whose word parts are still under the cap.
     * Only the word parts are counted; affixes and digits are not.
     */
    private static String newName(Random random, Set<String> used, Map<String, Integer> uses, int cap) {
        while (true) {
            Candidate candidate = candidate(random);
            String name = candidate.name();
            if (name.length() < MIN_NAME || name.length() > MAX_NAME || !NAME.matcher(name).matches()) {
                continue;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (isReserved(lower) || used.contains(lower)) {
                continue;
            }
            if (candidate.parts().stream().anyMatch(part -> uses.getOrDefault(part, 0) >= cap)) {
                continue;
            }
            used.add(lower);
            candidate.parts().forEach(part -> uses.merge(part, 1, Integer::sum));
            return name;
        }
    }

    private static boolean isReserved(String lowerName) {
        return RESERVED.stream().anyMatch(lowerName::contains);
    }

    /** A name and the lower-cased word-list entries it is built from. */
    private record Candidate(String name, List<String> parts) {
    }

    /** A weighted mix of the common Minecraft naming habits. The weights sum to 100. */
    private static Candidate candidate(Random random) {
        int roll = random.nextInt(100);
        if (roll < 22) { // first name + two digits or a birth year
            String first = pick(random, FIRST_NAMES);
            String number = random.nextBoolean()
                    ? String.valueOf(10 + random.nextInt(90))
                    : String.valueOf(1990 + random.nextInt(23));
            return new Candidate(first + number, lower(first));
        }
        if (roll < 36) { // first name + underscore + first name or word
            String first = pick(random, FIRST_NAMES);
            String second = random.nextBoolean() ? pick(random, FIRST_NAMES) : pick(random, WORDS);
            return new Candidate(first + "_" + second, lower(first, second));
        }
        if (roll < 48) { // CamelCase word pair
            String first = cap(pick(random, WORDS));
            String second = cap(pick(random, WORDS));
            return new Candidate(first + second, lower(first, second));
        }
        if (roll < 56) { // colour + word
            String color = cap(pick(random, COLORS));
            String word = cap(pick(random, WORDS));
            return new Candidate(color + word, lower(color, word));
        }
        if (roll < 64) { // word + underscore + tag
            String word = cap(pick(random, WORDS));
            return new Candidate(word + "_" + pick(random, TAGS), lower(word));
        }
        if (roll < 80) { // gamer prefix, base and suffix
            String base = random.nextBoolean() ? pick(random, FIRST_NAMES) : pick(random, WORDS);
            String prefix = pick(random, PREFIXES);
            String suffix = pick(random, SUFFIXES);
            if (prefix.equals("xX") && suffix.isEmpty()) {
                suffix = "Xx";
            }
            return new Candidate(prefix + base + suffix, lower(base));
        }
        // single word + two digits, e.g. Kiwi69
        String word = cap(pick(random, WORDS));
        return new Candidate(word + (10 + random.nextInt(90)), lower(word));
    }

    private static String pick(Random random, String[] list) {
        return list[random.nextInt(list.length)];
    }

    private static String cap(String word) {
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    private static List<String> lower(String... parts) {
        return Arrays.stream(parts).map(part -> part.toLowerCase(Locale.ROOT)).toList();
    }
}
