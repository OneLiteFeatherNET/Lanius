package net.onelitefeather.lanius.sim.population;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A simulated player. The UUID is the offline-mode UUID of the name, and the skin is an index into
 * {@link #DEFAULT_SKINS}, Minecraft's built-in default skins. No profile lookup is ever made.
 */
public record FakeIdentity(String name, UUID uuid, int skin, Rank rank) {

    public static final List<String> DEFAULT_SKINS = List.of(
            "Steve", "Alex", "Ari", "Kai", "Noor", "Sunny", "Zuri", "Efe", "Makena");

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    public FakeIdentity {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(uuid, "uuid");
        Objects.requireNonNull(rank, "rank");
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid fake name: " + name);
        }
        if (skin < 0 || skin >= DEFAULT_SKINS.size()) {
            throw new IllegalArgumentException("skin index out of range: " + skin);
        }
        if (!uuid.equals(offlineUuid(name))) {
            throw new IllegalArgumentException("uuid is not the offline uuid of " + name);
        }
    }

    public static FakeIdentity of(String name, int skin, Rank rank) {
        return new FakeIdentity(name, offlineUuid(name), skin, rank);
    }

    public static UUID offlineUuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    public String skinName() {
        return DEFAULT_SKINS.get(skin);
    }
}
