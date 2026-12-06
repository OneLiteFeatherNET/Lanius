package net.onelitefeather.lanius.wire;

import net.minestom.server.ServerProcess;
import net.minestom.server.network.ConnectionState;
import net.minestom.server.network.NetworkBuffer;
import net.minestom.server.network.packet.PacketReading;
import net.minestom.server.network.packet.PacketVanilla;
import net.minestom.server.network.packet.client.ClientPacket;
import net.minestom.server.network.player.PlayerConnection;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.zip.DataFormatException;

/**
 * Builds raw serverbound frames and feeds them through the packet parser the socket reader uses, so tests exercise
 * the same decode path as a real connection. Everything stays in memory; no socket is opened.
 */
public final class Frames {

    private static final int LOGIN_START_ID = 0x00;
    private static final int LOGIN_ACKNOWLEDGED_ID = 0x03;

    private Frames() {
    }

    /** Handshake frame: protocol version, host, port and intent (1 status, 2 login, 3 transfer). */
    public static byte[] handshake(int protocol, String host, int port, int intent) {
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        writeVarInt(payload, 0x00);
        writeVarInt(payload, protocol);
        writeString(payload, host);
        payload.write((port >>> 8) & 0xFF);
        payload.write(port & 0xFF);
        writeVarInt(payload, intent);
        return framed(payload.toByteArray());
    }

    /** LoginStart frame with the name as UTF-8; the UUID is written only when given. */
    public static byte[] loginStart(String name, UUID uuid) {
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        writeVarInt(payload, LOGIN_START_ID);
        writeString(payload, name);
        if (uuid != null) {
            payload.writeBytes(ByteBuffer.allocate(16)
                    .putLong(uuid.getMostSignificantBits())
                    .putLong(uuid.getLeastSignificantBits())
                    .array());
        }
        return framed(payload.toByteArray());
    }

    /** A frame with an arbitrary packet id and body, for malformed and unexpected input. */
    public static byte[] raw(int packetId, byte[] body) {
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        writeVarInt(payload, packetId);
        payload.writeBytes(body);
        return framed(payload.toByteArray());
    }

    /** LoginAcknowledged frame, a LOGIN packet that is not LoginStart. */
    public static byte[] loginAcknowledged() {
        return raw(LOGIN_ACKNOWLEDGED_ID, new byte[0]);
    }

    /** Decodes the frames in one read, as the socket reader does, and then processes the packets in order. */
    public static void feed(ServerProcess process, PlayerConnection connection, byte[]... frames) {
        byte[] bytes = concat(frames);
        NetworkBuffer buffer = NetworkBuffer.wrap(bytes, 0, bytes.length);
        PacketReading.Result<ClientPacket> result;
        try {
            result = PacketReading.readPackets(buffer, process.server().packetParser(),
                    connection.getClientState(), PacketVanilla::nextClientState, false);
        } catch (DataFormatException e) {
            throw new AssertionError("frames could not be read", e);
        }
        if (result instanceof PacketReading.Result.Success<ClientPacket> success) {
            for (PacketReading.ParsedPacket<ClientPacket> parsed : success.packets()) {
                process.packetListener().processClientPacket(parsed.packet(), connection);
            }
        }
    }

    public static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    public static byte[] varInt(int value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarInt(out, value);
        return out.toByteArray();
    }

    private static byte[] framed(byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarInt(out, payload.length);
        out.writeBytes(payload);
        return out.toByteArray();
    }

    private static void writeString(ByteArrayOutputStream out, String text) {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, utf8.length);
        out.writeBytes(utf8);
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        int remaining = value;
        while ((remaining & ~0x7F) != 0) {
            out.write((remaining & 0x7F) | 0x80);
            remaining >>>= 7;
        }
        out.write(remaining);
    }
}
