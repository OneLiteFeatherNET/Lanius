package net.onelitefeather.lanius.wire;

import net.minestom.server.MinecraftServer;
import net.minestom.server.network.ConnectionState;
import net.minestom.server.network.NetworkBuffer;
import net.minestom.server.network.packet.PacketParser;
import net.minestom.server.network.packet.PacketReading;
import net.minestom.server.network.packet.PacketVanilla;
import net.minestom.server.network.packet.client.ClientPacket;
import net.minestom.server.network.packet.client.login.ClientLoginStartPacket;
import net.minestom.server.network.socket.Server;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.DataFormatException;

import static net.onelitefeather.lanius.wire.Frames.concat;
import static net.onelitefeather.lanius.wire.Frames.handshake;
import static net.onelitefeather.lanius.wire.Frames.loginAcknowledged;
import static net.onelitefeather.lanius.wire.Frames.loginStart;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests for the LOGIN override. They decode with Minestom's own reader and parser, so they fail when a
 * Minestom upgrade changes how the socket reader uses the parser or the packet registries.
 */
class LoginStartOverrideTest {

    private static final int LOGIN = 2;
    private static final int CURRENT = MinecraftServer.PROTOCOL_VERSION;
    private static final UUID STEVE_UUID = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void installReplacesTheParserThatTheSocketServerReads() {
        Server server = new Server(PacketVanilla.CLIENT_PACKET_PARSER);

        LoginStartOverride.install(server);

        assertNotSame(PacketVanilla.CLIENT_PACKET_PARSER, server.packetParser(),
                "the socket server must read through the overridden parser");
    }

    @Test
    void foreignLoginStartIsDecodedFromTheSameReadAsItsHandshake() {
        Server server = installed();

        List<ClientPacket> packets = decode(server, handshake(47, "example.org", 25565, LOGIN),
                loginStart("Steve", null));

        assertEquals(2, packets.size(), "the handshake and the LoginStart must both be decoded in one read");
        assertInstanceOf(ClientLoginStartPacket.class, packets.get(1), "the second packet must be LoginStart");
    }

    @Test
    void foreignLoginStartCarriesTheNameAsSent() {
        Server server = installed();

        ClientLoginStartPacket packet = loginStartOf(decode(server, handshake(47, "example.org", 25565, LOGIN),
                loginStart("Steve", null)));

        assertEquals("Steve", packet.username(), "the name is read by the foreign layout, not by Minestom's");
    }

    @Test
    void foreignAttemptIsTakenOnceWithItsNameAndNoUuidForOldLayout() {
        Server server = installed();
        ClientLoginStartPacket packet = loginStartOf(decode(server, handshake(47, "example.org", 25565, LOGIN),
                loginStart("Steve", null)));

        LoginStartOverride.ForeignLogin attempt = LoginStartOverride.take(packet);

        assertTrue(attempt.loginStart(), "a LoginStart must be an attempt");
        assertEquals("Steve", attempt.name());
        assertNull(attempt.uuid(), "protocol 47 carries no UUID that is read");
        assertFalse(attempt.malformed());
        assertNull(LoginStartOverride.take(packet), "an attempt is taken only once");
    }

    @Test
    void foreignUuidIsReadForProtocolNineteenPointThree() {
        Server server = installed();
        ClientLoginStartPacket packet = loginStartOf(decode(server, handshake(761, "example.org", 25565, LOGIN),
                loginStart("Steve", STEVE_UUID)));

        LoginStartOverride.ForeignLogin attempt = LoginStartOverride.take(packet);

        assertEquals(STEVE_UUID, attempt.uuid(), "the 16-byte UUID of protocol 761 must be read");
    }

    @Test
    void supportedVersionIsLeftToMinestomAndTakesNoForeignAttempt() {
        Server server = installed();
        ClientLoginStartPacket packet = loginStartOf(decode(server, handshake(CURRENT, "example.org", 25565, LOGIN),
                loginStart("Steve", STEVE_UUID)));

        assertEquals("Steve", packet.username());
        assertEquals(STEVE_UUID, packet.profileId(), "Minestom's own decoder reads the UUID of the supported version");
        assertNull(LoginStartOverride.take(packet), "a supported-version LoginStart is not a foreign attempt");
    }

    @Test
    void secondLoginStartOnTheSameConnectionIsNotAnAttempt() {
        Server server = installed();

        List<ClientPacket> packets = decode(server, handshake(47, "example.org", 25565, LOGIN),
                loginStart("Steve", null), loginStart("Alex", null));
        LoginStartOverride.ForeignLogin second = LoginStartOverride.take((ClientLoginStartPacket) packets.get(2));

        assertFalse(second.loginStart(), "only the first LoginStart of a connection is the attempt");
    }

    @Test
    void firstPacketThatIsNotLoginStartIsNotAnAttempt() {
        Server server = installed();
        ClientLoginStartPacket packet = loginStartOf(decode(server, handshake(47, "example.org", 25565, LOGIN),
                loginAcknowledged()));

        assertFalse(LoginStartOverride.take(packet).loginStart(), "a packet that is not LoginStart records no login");
    }

    @Test
    void malformedForeignFrameIsFlaggedInsteadOfThrowing() {
        Server server = installed();
        byte[] declaresTwoThousandBytes = concat(Frames.varInt(2000), new byte[]{'S', 't'});

        ClientLoginStartPacket packet = loginStartOf(decode(server, handshake(47, "example.org", 25565, LOGIN),
                Frames.raw(0x00, declaresTwoThousandBytes)));

        LoginStartOverride.ForeignLogin attempt = LoginStartOverride.take(packet);
        assertTrue(attempt.malformed(), "a name longer than 256 bytes must be flagged");
        assertEquals("", attempt.name());
    }

    private static Server installed() {
        Server server = new Server(PacketVanilla.CLIENT_PACKET_PARSER);
        LoginStartOverride.install(server);
        return server;
    }

    private static ClientLoginStartPacket loginStartOf(List<ClientPacket> packets) {
        assertEquals(2, packets.size(), "expected a handshake and one login packet, got " + packets);
        return assertInstanceOf(ClientLoginStartPacket.class, packets.get(1));
    }

    /** Reads the frames in one pass with the server's parser, as the socket reader does. */
    private static List<ClientPacket> decode(Server server, byte[]... frames) {
        byte[] bytes = concat(frames);
        PacketParser.Client parser = server.packetParser();
        try {
            PacketReading.Result<ClientPacket> result = PacketReading.readPackets(
                    NetworkBuffer.wrap(bytes, 0, bytes.length), parser, ConnectionState.HANDSHAKE,
                    PacketVanilla::nextClientState, false);
            assertInstanceOf(PacketReading.Result.Success.class, result, "frames must decode");
            List<ClientPacket> packets = new ArrayList<>();
            for (PacketReading.ParsedPacket<ClientPacket> parsed : ((PacketReading.Result.Success<ClientPacket>) result).packets()) {
                packets.add(parsed.packet());
            }
            return packets;
        } catch (DataFormatException e) {
            throw new AssertionError("frames could not be read", e);
        }
    }
}
