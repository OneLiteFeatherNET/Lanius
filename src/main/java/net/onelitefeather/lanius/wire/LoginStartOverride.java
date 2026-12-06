package net.onelitefeather.lanius.wire;

import net.minestom.server.MinecraftServer;
import net.minestom.server.network.ConnectionState;
import net.minestom.server.network.NetworkBuffer;
import net.minestom.server.network.packet.PacketParser;
import net.minestom.server.network.packet.PacketRegistry;
import net.minestom.server.network.packet.client.ClientPacket;
import net.minestom.server.network.packet.client.handshake.ClientHandshakePacket;
import net.minestom.server.network.packet.client.login.ClientLoginStartPacket;
import net.minestom.server.network.socket.Server;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Lets the honeypot read the LoginStart of a client whose protocol version Minestom does not implement.
 *
 * <p>Minestom reads the packets of a connection with the parser its socket {@link Server} holds, and it reads every
 * frame of a read before it processes any of them. A foreign LoginStart would therefore be decoded with Minestom's
 * layout, which is wrong for that version. This override replaces the parser of the server with one whose handshake
 * and LOGIN registries hand Minestom a {@link ClientLoginStartPacket} built by {@link LoginStartParser}, using the
 * protocol version that the connection's own handshake announced earlier in the same read thread.
 *
 * <p>Why this is safe: the socket reader gives each connection its own virtual thread, and both the decode and the
 * processing of its packets run on that thread. The per-connection state is therefore a thread-local, set by the
 * handshake that the decoder reads first. Supported protocol versions never touch the override and keep Minestom's
 * own decoder.
 *
 * <p>Upgrade risk: the override depends on Minestom's private field {@code Server.packetParser}, on the registry
 * contract ({@code packetInfo(int)} followed by {@code PacketInfo.serializer().read}), and on the processing order
 * above. {@link #install(Server)} fails loudly when the field is gone, and {@code LoginStartOverrideTest} fails when
 * the decoding path changes.
 */
public final class LoginStartOverride {

    private static final int LOGIN_START_ID = 0x00;

    private static final ThreadLocal<ReadState> STATE = ThreadLocal.withInitial(ReadState::new);

    /**
     * A foreign-version LOGIN frame as read from the wire.
     *
     * @param loginStart whether the frame was the first LoginStart of its connection (the attempt)
     * @param name       the decoded name, empty when not read completely
     * @param uuid       the decoded UUID, or {@code null} when none was read
     * @param malformed  whether the frame was malformed
     */
    public record ForeignLogin(boolean loginStart, String name, @Nullable UUID uuid, boolean malformed) {
    }

    private LoginStartOverride() {
    }

    /** Replaces the parser of {@code server} with the overriding one. Call before the server starts reading. */
    public static void install(Server server) {
        PacketParser.Client vanilla = server.packetParser();
        PacketParser.Client overriding = new PacketParser.Client(
                new HandshakeRegistry(vanilla.handshake()),
                vanilla.status(),
                new LoginRegistry(vanilla.login()),
                vanilla.configuration(),
                vanilla.play());
        try {
            Field field = Server.class.getDeclaredField("packetParser");
            field.setAccessible(true);
            field.set(server, overriding);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Minestom's socket Server no longer keeps its packet parser in the field "
                    + "'packetParser'; LoginStartOverride must be updated for this Minestom version", e);
        }
    }

    /**
     * The foreign-version record of a LoginStart that was read on this thread, removed from the pending set. Returns
     * {@code null} for a LoginStart of a supported protocol version.
     */
    public static @Nullable ForeignLogin take(ClientLoginStartPacket packet) {
        return STATE.get().pending.remove(packet);
    }

    /** What this thread's connection announced and what has been read from it. */
    private static final class ReadState {
        private int protocolVersion = MinecraftServer.PROTOCOL_VERSION;
        private boolean attempted;
        private final Map<ClientLoginStartPacket, ForeignLogin> pending = new IdentityHashMap<>();

        private boolean foreign() {
            return protocolVersion != MinecraftServer.PROTOCOL_VERSION;
        }

        private void beginConnection(int announcedProtocol) {
            protocolVersion = announcedProtocol;
            attempted = false;
            pending.clear();
        }
    }

    private record HandshakeRegistry(PacketRegistry<ClientPacket.Handshake> base)
            implements PacketRegistry<ClientPacket.Handshake> {

        @Override
        public ClientPacket.Handshake create(int packetId, NetworkBuffer reader) {
            return packetInfo(packetId).serializer().read(reader);
        }

        @Override
        public PacketInfo<ClientPacket.Handshake> packetInfo(Class<?> packetClass) {
            return base.packetInfo(packetClass);
        }

        @Override
        public PacketInfo<ClientPacket.Handshake> packetInfo(int packetId) {
            PacketInfo<ClientPacket.Handshake> info = base.packetInfo(packetId);
            if (packetId != 0x00) {
                return info;
            }
            NetworkBuffer.Type<ClientPacket.Handshake> serializer = info.serializer();
            return new PacketInfo<>(info.packetClass(), info.id(), new NetworkBuffer.Type<>() {
                @Override
                public void write(NetworkBuffer buffer, ClientPacket.Handshake value) {
                    serializer.write(buffer, value);
                }

                @Override
                public ClientPacket.Handshake read(NetworkBuffer buffer) {
                    ClientPacket.Handshake handshake = serializer.read(buffer);
                    if (handshake instanceof ClientHandshakePacket announced) {
                        STATE.get().beginConnection(announced.protocolVersion());
                    }
                    return handshake;
                }
            });
        }

        @Override
        public ConnectionState state() {
            return base.state();
        }

        @Override
        public ConnectionSide side() {
            return base.side();
        }

        @Override
        public Iterator<PacketInfo<? extends ClientPacket.Handshake>> iterator() {
            return base.iterator();
        }
    }

    private record LoginRegistry(PacketRegistry<ClientPacket.Login> base) implements PacketRegistry<ClientPacket.Login> {

        @Override
        public ClientPacket.Login create(int packetId, NetworkBuffer reader) {
            return packetInfo(packetId).serializer().read(reader);
        }

        @Override
        public PacketInfo<ClientPacket.Login> packetInfo(Class<?> packetClass) {
            return base.packetInfo(packetClass);
        }

        @Override
        public PacketInfo<ClientPacket.Login> packetInfo(int packetId) {
            if (!STATE.get().foreign()) {
                return base.packetInfo(packetId);
            }
            boolean loginStart = packetId == LOGIN_START_ID;
            return new PacketInfo<>(ClientLoginStartPacket.class, packetId, foreignSerializer(loginStart));
        }

        @Override
        public ConnectionState state() {
            return base.state();
        }

        @Override
        public ConnectionSide side() {
            return base.side();
        }

        @Override
        public Iterator<PacketInfo<? extends ClientPacket.Login>> iterator() {
            return base.iterator();
        }

        private static NetworkBuffer.Type<ClientPacket.Login> foreignSerializer(boolean loginStart) {
            return new NetworkBuffer.Type<>() {
                @Override
                public void write(NetworkBuffer buffer, ClientPacket.Login value) {
                    throw new UnsupportedOperationException("the honeypot only reads LoginStart from foreign clients");
                }

                @Override
                public ClientPacket.Login read(NetworkBuffer buffer) {
                    return readForeign(buffer, loginStart);
                }
            };
        }

        /** Consumes the rest of the frame and records it; never throws, so Minestom's read keeps its state. */
        private static ClientLoginStartPacket readForeign(NetworkBuffer buffer, boolean loginStart) {
            byte[] frame = buffer.read(NetworkBuffer.RAW_BYTES);
            ReadState state = STATE.get();
            ClientLoginStartPacket packet;
            if (loginStart && !state.attempted) {
                state.attempted = true;
                LoginStartParser.Parsed parsed = LoginStartParser.parse(frame, state.protocolVersion);
                packet = new ClientLoginStartPacket(parsed.name(), parsed.uuid());
                state.pending.put(packet, new ForeignLogin(true, parsed.name(), parsed.uuid(), parsed.malformed()));
            } else {
                packet = new ClientLoginStartPacket("", null);
                state.pending.put(packet, new ForeignLogin(false, "", null, false));
            }
            return packet;
        }
    }
}
