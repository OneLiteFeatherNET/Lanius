package net.onelitefeather.lanius.wire;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginStartParserTest {

    private static final UUID UUID_VALUE = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");

    @ParameterizedTest(name = "protocol {0} reads the name only")
    @MethodSource("oldLayouts")
    void protocolsBeforeNineteenPointThreeReadTheNameOnly(int protocol) {
        byte[] frame = concat(string("Steve"), uuidBytes(UUID_VALUE));

        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, protocol);

        assertEquals("Steve", parsed.name(), "name must be read as the first field");
        assertNull(parsed.uuid(), "no UUID may be read for protocol " + protocol);
        assertFalse(parsed.malformed(), "a complete name-only frame is not malformed");
    }

    static Stream<Arguments> oldLayouts() {
        return Stream.of(Arguments.of(47), Arguments.of(758), Arguments.of(759), Arguments.of(760));
    }

    @Test
    void protocolNineteenPointOneReadsNoUuidEvenWhenSixteenBytesFollow() {
        byte[] frame = concat(string("Steve"), uuidBytes(UUID_VALUE));

        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, 760);

        assertNull(parsed.uuid(), "the UUID sits behind signature data for 759 and 760 and must not be read");
    }

    @Test
    void protocolNineteenPointThreeReadsTheNameAndTheUuid() {
        byte[] frame = concat(string("Steve"), uuidBytes(UUID_VALUE));

        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, 761);

        assertEquals("Steve", parsed.name(), "name must be read");
        assertEquals(UUID_VALUE, parsed.uuid(), "the 16 bytes after the name are the UUID, big-endian");
        assertFalse(parsed.malformed(), "a complete frame is not malformed");
    }

    @Test
    void uuidIsRenderedAsLowerCaseCanonicalString() {
        byte[] frame = concat(string("Steve"), uuidBytes(UUID.fromString("0123ABCD-89AB-CDEF-0123-456789ABCDEF")));

        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, 761);

        assertEquals("0123abcd-89ab-cdef-0123-456789abcdef", parsed.uuid().toString());
    }

    @Test
    void emptyNameGivesTheEmptyStringAndIsNotMalformed() {
        byte[] frame = concat(string(""), uuidBytes(UUID_VALUE));

        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, 761);

        assertEquals("", parsed.name(), "an empty name is read as the empty string");
        assertEquals(UUID_VALUE, parsed.uuid());
        assertFalse(parsed.malformed(), "an empty name is a legal, if odd, frame");
    }

    @Test
    void parsedNameIsNotTruncatedSoTheClassifierSeesTheFullName() {
        String longName = "a".repeat(100);

        LoginStartParser.Parsed parsed = LoginStartParser.parse(string(longName), 47);

        assertEquals(longName, parsed.name(), "the parser keeps the full name; only the attribute is truncated");
    }

    @Test
    void attributeNameKeepsTheFirstSixtyFourCodePointsWithoutSplittingASurrogatePair() {
        String name = "a".repeat(63) + "😀" + "bcd";

        String attribute = LoginStartParser.attributeName(name);

        assertEquals("a".repeat(63) + "😀", attribute, "63 letters plus the emoji make 64 code points");
        assertEquals(64, attribute.codePointCount(0, attribute.length()));
    }

    @Test
    void attributeNameLeavesShortNamesUnchanged() {
        assertEquals("Steve", LoginStartParser.attributeName("Steve"));
    }

    @ParameterizedTest(name = "malformed: {0}")
    @MethodSource("malformedFrames")
    void malformedFrameIsFlaggedAndNeverThrows(String label, byte[] frame, int protocol) {
        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, protocol);

        assertTrue(parsed.malformed(), "frame must be flagged as malformed: " + label);
    }

    static Stream<Arguments> malformedFrames() {
        byte[] fiveContinuationBytes = {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x01};
        byte[] declaresTooLong = concat(varInt(300), new byte[300]);
        byte[] endsInsideName = concat(varInt(10), "Ste".getBytes(StandardCharsets.UTF_8));
        byte[] invalidUtf8 = concat(varInt(3), new byte[]{'S', (byte) 0xC3, (byte) 0x28});
        byte[] truncatedUuid = concat(string("Steve"), new byte[10]);
        byte[] oversized = concat(string("Steve"), new byte[1024]);
        return Stream.of(
                Arguments.of("VarInt longer than five bytes", fiveContinuationBytes, 761),
                Arguments.of("declared name above 256 bytes", declaresTooLong, 47),
                Arguments.of("frame ends inside the name", endsInsideName, 47),
                Arguments.of("invalid UTF-8 in the name", invalidUtf8, 47),
                Arguments.of("frame ends inside the UUID of protocol 761", truncatedUuid, 761),
                Arguments.of("frame above 1024 bytes", oversized, 47));
    }

    @Test
    void overlongDeclaredNameGivesTheEmptyStringWithoutReadingFurther() {
        byte[] declaresTooLong = concat(varInt(300), new byte[300]);

        LoginStartParser.Parsed parsed = LoginStartParser.parse(declaresTooLong, 47);

        assertEquals("", parsed.name(), "a name that is not read completely is recorded as empty");
    }

    @Test
    void frameEndingInsideTheNameGivesTheEmptyString() {
        LoginStartParser.Parsed parsed = LoginStartParser.parse(concat(varInt(10), "Ste".getBytes(StandardCharsets.UTF_8)), 47);

        assertEquals("", parsed.name(), "a name that is cut off is recorded as empty");
    }

    @Test
    void truncatedUuidIsAbsentForProtocolNineteenPointThree() {
        byte[] frame = concat(string("Steve"), new byte[10]);

        LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, 761);

        assertNull(parsed.uuid(), "a UUID that is not complete must not be recorded");
        assertEquals("Steve", parsed.name(), "the name was complete and must still be recorded");
    }

    @Test
    void invalidUtf8IsReplacedWithReplacementCharacters() {
        LoginStartParser.Parsed parsed = LoginStartParser.parse(concat(varInt(3), new byte[]{'S', (byte) 0xC3, (byte) 0x28}), 47);

        assertTrue(parsed.name().contains("�"), "invalid bytes must appear as replacement characters: " + parsed.name());
    }

    private static byte[] string(String text) {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        return concat(varInt(utf8.length), utf8);
    }

    private static byte[] uuidBytes(UUID uuid) {
        return java.nio.ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits()).array();
    }

    private static byte[] varInt(int value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int remaining = value;
        while ((remaining & ~0x7F) != 0) {
            out.write((remaining & 0x7F) | 0x80);
            remaining >>>= 7;
        }
        out.write(remaining);
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
