package net.onelitefeather.lanius.wire;

import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Reads the LoginStart payload of a protocol version that Minestom does not decode. Pure: no clock, no I/O.
 * The name is always the first field; the 16-byte UUID follows it from protocol 761 on (1.19.3).
 * Never throws: whatever could not be read completely is absent, and {@link Parsed#malformed()} says so.
 */
public final class LoginStartParser {

    /** Frames above this size are not read; the honeypot is not expected to see a LoginStart this large. */
    public static final int FRAME_LIMIT = 1024;

    /** Declared name lengths above this many bytes are malformed (64 characters at 4 bytes each). */
    static final int NAME_BYTES_LIMIT = 256;

    /** Length of the name attribute written to log records. */
    static final int NAME_ATTRIBUTE_LIMIT = 64;

    /** First protocol version whose LoginStart carries the UUID directly after the name. */
    static final int UUID_PROTOCOL = 761;

    private static final int VAR_INT_LIMIT = 5;
    private static final int UUID_BYTES = 16;

    private LoginStartParser() {
    }

    /**
     * The result of a read.
     *
     * @param name      the name as sent and decoded as UTF-8, or the empty string when it was not read completely
     * @param uuid      the UUID, or {@code null} when the protocol does not carry one that is read, or it was not complete
     * @param malformed whether the frame was incomplete, oversized or otherwise not a well-formed LoginStart
     */
    public record Parsed(String name, @Nullable UUID uuid, boolean malformed) {
    }

    /** Parses the payload of a LoginStart frame after its packet id, for the announced protocol version. */
    public static Parsed parse(byte[] frame, int protocolVersion) {
        if (frame.length > FRAME_LIMIT) {
            return malformed();
        }
        int position = 0;
        int length = 0;
        int shift = 0;
        while (true) {
            if (position >= frame.length || position >= VAR_INT_LIMIT) {
                return malformed();
            }
            byte current = frame[position++];
            length |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                break;
            }
            shift += 7;
        }
        if (length < 0 || length > NAME_BYTES_LIMIT || length > frame.length - position) {
            return malformed();
        }
        boolean validUtf8 = isValidUtf8(frame, position, length);
        String name = new String(frame, position, length, StandardCharsets.UTF_8);
        position += length;
        if (protocolVersion < UUID_PROTOCOL) {
            return new Parsed(name, null, !validUtf8);
        }
        if (frame.length - position < UUID_BYTES) {
            return new Parsed(name, null, true);
        }
        ByteBuffer bytes = ByteBuffer.wrap(frame, position, UUID_BYTES);
        return new Parsed(name, new UUID(bytes.getLong(), bytes.getLong()), !validUtf8);
    }

    /** The name as written to log records: its first 64 code points, never splitting a surrogate pair. */
    public static String attributeName(String name) {
        int codePoints = name.codePointCount(0, name.length());
        if (codePoints <= NAME_ATTRIBUTE_LIMIT) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, NAME_ATTRIBUTE_LIMIT));
    }

    private static Parsed malformed() {
        return new Parsed("", null, true);
    }

    private static boolean isValidUtf8(byte[] bytes, int offset, int length) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, length));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}
