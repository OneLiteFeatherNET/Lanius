package net.onelitefeather.lanius.wire;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientUuidKindTest {

    // Literals computed once with the reference formula UUID.nameUUIDFromBytes("OfflinePlayer:" + name), UTF-8.
    private static final UUID OFFLINE_STEVE = UUID.fromString("5627dd98-e6be-3c21-b8a8-e92344183641");
    private static final UUID OFFLINE_EMPTY = UUID.fromString("fc5bc365-aedf-30a8-8b89-04e462e29bde");
    private static final UUID OFFLINE_70_A = UUID.fromString("f8ea8f90-5297-37d8-a5d6-67c15a5b3b54");

    @Test
    void offlineUuidOfTheNameIsClassifiedOffline() {
        assertEquals(Optional.of("offline"), ClientUuidKind.of("Steve", OFFLINE_STEVE));
    }

    @Test
    void anyOtherUuidIsClassifiedOther() {
        UUID premium = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

        assertEquals(Optional.of("other"), ClientUuidKind.of("Steve", premium));
    }

    @Test
    void offlineUuidOfAnotherNameIsClassifiedOther() {
        assertEquals(Optional.of("other"), ClientUuidKind.of("Alex", OFFLINE_STEVE));
    }

    @Test
    void emptyNameIsClassifiedWithTheOfflineUuidOfTheEmptyName() {
        assertEquals(Optional.of("offline"), ClientUuidKind.of("", OFFLINE_EMPTY));
    }

    @Test
    void nameLongerThanSixtyFourCharactersIsClassifiedWithItsFullValue() {
        String name = "a".repeat(70);

        assertEquals(Optional.of("offline"), ClientUuidKind.of(name, OFFLINE_70_A),
                "the derivation uses the full name, not the 64-character attribute");
    }

    @Test
    void absentUuidGivesNoKind() {
        assertEquals(Optional.empty(), ClientUuidKind.of("Steve", null));
    }
}
