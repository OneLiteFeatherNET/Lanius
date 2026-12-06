package net.onelitefeather.lanius.wire;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Classifies the UUID a client sent. A cracked client sends the offline-mode UUID derived from its name; any other
 * UUID, including the UUID of a premium account, is {@code other}. Pure: the same inputs always give the same kind.
 */
public final class ClientUuidKind {

    public static final String OFFLINE = "offline";
    public static final String OTHER = "other";

    private ClientUuidKind() {
    }

    /** The kind of the UUID sent with {@code name}, or empty when no UUID was sent. The name is the full name. */
    public static Optional<String> of(String name, @Nullable UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        return Optional.of(offlineUuid(name).equals(uuid) ? OFFLINE : OTHER);
    }

    private static UUID offlineUuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }
}
