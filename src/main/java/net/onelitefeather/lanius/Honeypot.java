package net.onelitefeather.lanius;

import net.kyori.adventure.text.Component;
import net.minestom.server.MinecraftServer;
import net.minestom.server.ServerProcess;
import net.minestom.server.event.GlobalEventHandler;
import net.minestom.server.event.player.AsyncPlayerConfigurationEvent;
import net.minestom.server.event.player.PlayerBlockBreakEvent;
import net.minestom.server.event.player.PlayerBlockPlaceEvent;
import net.minestom.server.event.player.PlayerChatEvent;
import net.minestom.server.event.player.PlayerCommandEvent;
import net.minestom.server.event.player.PlayerPacketEvent;
import net.minestom.server.event.player.PlayerPluginMessageEvent;
import net.minestom.server.event.server.ServerListPingEvent;
import net.minestom.server.entity.Player;
import net.minestom.server.instance.Instance;
import net.minestom.server.listener.manager.PacketListenerManager;
import net.minestom.server.listener.preplay.HandshakeListener;
import net.minestom.server.listener.preplay.LoginListener;
import net.minestom.server.network.ConnectionState;
import net.minestom.server.network.packet.client.common.ClientKeepAlivePacket;
import net.minestom.server.network.packet.client.common.ClientPongPacket;
import net.minestom.server.network.packet.client.play.ClientTickEndPacket;
import net.minestom.server.network.packet.client.handshake.ClientHandshakePacket;
import net.minestom.server.network.packet.client.login.ClientLoginStartPacket;
import net.minestom.server.network.player.PlayerConnection;
import net.minestom.server.ping.Status;
import net.minestom.server.timer.TaskSchedule;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import net.onelitefeather.lanius.sim.Interaction;
import net.onelitefeather.lanius.sim.Simulation;
import net.onelitefeather.lanius.sim.paper.LegacyPing;
import net.onelitefeather.lanius.sim.paper.QueryServer;
import net.onelitefeather.lanius.sim.paper.ServerFacts;
import net.onelitefeather.lanius.traffic.LegacyRecognition;
import net.onelitefeather.lanius.wire.ClientUuidKind;
import net.onelitefeather.lanius.wire.LoginStartOverride;
import net.onelitefeather.lanius.wire.LoginStartParser;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.channels.SocketChannel;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Wires the honeypot into one Minestom process: the handshake and login listeners observe packets before
 * the default behaviour runs, and the event handlers answer and record what clients do.
 */
final class Honeypot {

    static final Component OUTDATED_CLIENT = Component.text("Outdated client. Please use a supported Minecraft version.");
    static final Component INVALID_USERNAME = Component.text("Invalid username");
    static final Component SERVER_FULL = Component.text("The server is full");

    private static final String BRAND_CHANNEL = "minecraft:brand";
    private static final int ADDRESS_LIMIT = 255;
    private static final int TEXT_LIMIT = 256;
    private static final int BYTE_EXPORT_TICKS = 200;
    private static final int BRAND_LIMIT = 64;
    private static final String LEGACY_INTENT = "legacy";

    private final ServerProcess process;
    private final LaniusConfig config;
    private final Telemetry telemetry;
    private final GeoLookup geo;
    private final Sessions sessions;
    private final Clock clock;
    private final EventLog log;
    private final Predicate<SocketAddress> publicSource;
    private @Nullable Simulation simulation;
    private @Nullable Instance spawnWorld;
    private @Nullable QueryServer query;

    Honeypot(ServerProcess process, LaniusConfig config, Clock clock, Supplier<UUID> ids,
             Telemetry telemetry, EventLog log, GeoLookup geo) {
        this(process, config, clock, ids, telemetry, log, geo, SourceAddress::isPublic);
    }

    Honeypot(ServerProcess process, LaniusConfig config, Clock clock, Supplier<UUID> ids,
             Telemetry telemetry, EventLog log, GeoLookup geo, Predicate<SocketAddress> publicSource) {
        this.process = process;
        this.config = config;
        this.telemetry = telemetry;
        this.geo = geo;
        this.clock = clock;
        this.log = log;
        this.publicSource = publicSource;
        this.sessions = new Sessions(clock, ids, log, telemetry, config.idleTimeout(), config.maxPlayers(), publicSource,
                this::answerLegacy);
    }

    void start() {
        LoginStartOverride.install(process.server());
        if (config.simulation()) {
            simulation = Simulation.start(process, simulationSettings(), clock, sessions::admittedCount,
                    this::onInteraction);
            telemetry.simulatedPlayers(simulation::fakeCount);
            spawnWorld = simulation.lobbyInstance();
            if (config.queryEnabled()) {
                query = simulation.openQuery(config.queryPort(), this::recordQuery);
            }
        } else {
            spawnWorld = process.instance().createInstanceContainer();
        }
        PacketListenerManager packets = process.packetListener();
        packets.setListener(ConnectionState.HANDSHAKE, ClientHandshakePacket.class, this::onHandshake);
        packets.setListener(ConnectionState.LOGIN, ClientLoginStartPacket.class, this::onLoginStart);

        GlobalEventHandler events = process.eventHandler();
        events.addListener(ServerListPingEvent.class, this::onPing);
        events.addListener(AsyncPlayerConfigurationEvent.class, this::onConfiguration);
        events.addListener(PlayerCommandEvent.class, this::onCommand);
        events.addListener(PlayerChatEvent.class, this::onChat);
        events.addListener(PlayerPluginMessageEvent.class, this::onPluginMessage);
        events.addListener(PlayerPacketEvent.class, this::onPlayPacket);
        events.addListener(PlayerBlockBreakEvent.class, event -> event.setCancelled(true));
        events.addListener(PlayerBlockPlaceEvent.class, event -> event.setCancelled(true));

        process.scheduler().buildTask(sessions::sweep).repeat(TaskSchedule.tick(1)).schedule();
        process.scheduler().buildTask(sessions::exportBytes).repeat(TaskSchedule.tick(BYTE_EXPORT_TICKS)).schedule();
    }

    /** The simulation, or null when it is switched off. */
    @Nullable Simulation simulation() {
        return simulation;
    }

    /** Observes every accepted socket: the sessions are created there, and the sockets are counted through it. */
    Sessions accepts() {
        return sessions;
    }

    /** Stops accepting connections and closes every open session, so each writes its disconnect record. */
    void stop() {
        process.server().stop();
        sessions.closeAll();
        if (query != null) {
            try {
                query.close();
            } catch (IOException e) {
                // The port is released with the process; a failing close changes nothing that is recorded.
            }
        }
    }

    private Simulation.Settings simulationSettings() {
        return new Simulation.Settings(config.serverName(), config.motd(), config.displayMaxPlayers(),
                config.fakeMin(), config.fakeMax(), config.fakeZone(), config.fakeSeed(), config.paperBuild());
    }

    /** One accepted query request. Only public sources are recorded, and never as a session. */
    void recordQuery(InetSocketAddress source, String kind) {
        if (kind.equals("invalid") || source.getAddress() == null || !publicSource.test(source)) {
            return;
        }
        Geo located = geo.lookup(source.getAddress());
        Attributes attributes = Attributes.builder()
                .put(Fields.EVENT, "query")
                .put(Fields.CLIENT_ADDRESS, source.getAddress().getHostAddress())
                .put(Fields.QUERY_KIND, kind.equals("handshake") ? "handshake" : "stat")
                .build();
        log.write(clock.instant(), geoAttributes(located, attributes));
    }

    private void onHandshake(ClientHandshakePacket packet, PlayerConnection connection) {
        Session session = sessions.forConnection(connection);
        sessions.touch(session);
        if (!session.silent()) {
            recordHandshake(session, connection, packet);
        }

        if (packet.serverAddress().length() > ADDRESS_LIMIT) {
            connection.disconnect();
            return;
        }
        boolean login = packet.intent() != ClientHandshakePacket.Intent.STATUS;
        if (login && packet.protocolVersion() != MinecraftServer.PROTOCOL_VERSION) {
            // The LoginStart is read from its raw frame by LoginStartOverride; the refusal follows its record.
            return;
        }
        HandshakeListener.listener(packet, connection);
    }

    private void recordHandshake(Session session, PlayerConnection connection, ClientHandshakePacket packet) {
        String intent = intentName(packet.intent());
        Geo located = geoOf(connection);

        telemetry.handshake(intent, packet.protocolVersion(), located.countryOrUnknown());
        session.record("handshake", geoAttributes(located, Attributes.builder()
                .put(Fields.CLIENT_ADDRESS, clientAddress(connection))
                .put(Fields.INTENT, intent)
                .put(Fields.PROTOCOL_VERSION, (long) packet.protocolVersion())
                .put(Fields.SERVER_ADDRESS, truncate(packet.serverAddress(), ADDRESS_LIMIT))
                .put(Fields.SERVER_PORT, (long) packet.serverPort())
                .build()));
        recordPayloads(session, packet.serverAddress(), PayloadSource.SERVER_ADDRESS);
    }

    /** Every LoginStart is an attempt: it is recorded once, before the client is refused or admitted. */
    private void onLoginStart(ClientLoginStartPacket packet, PlayerConnection connection) {
        Session session = sessions.forConnection(connection);
        sessions.touch(session);
        LoginStartOverride.ForeignLogin foreign = LoginStartOverride.take(packet);
        if (foreign != null) {
            onForeignLoginStart(session, connection, foreign);
            return;
        }
        String username = packet.username();
        recordPayloads(session, username, PayloadSource.USERNAME);
        recordLogin(session, connection, username, packet.profileId());
        if (!isValidUsername(username)) {
            connection.kick(INVALID_USERNAME);
            return;
        }
        LoginListener.loginStartListener(packet, connection);
    }

    /** A foreign version is refused only after its LoginStart is recorded; a malformed frame is dropped silently. */
    private void onForeignLoginStart(Session session, PlayerConnection connection, LoginStartOverride.ForeignLogin foreign) {
        if (!foreign.loginStart()) {
            connection.kick(OUTDATED_CLIENT);
            return;
        }
        recordPayloads(session, foreign.name(), PayloadSource.USERNAME);
        recordLogin(session, connection, foreign.name(), foreign.uuid());
        if (foreign.malformed()) {
            connection.disconnect();
            return;
        }
        connection.kick(OUTDATED_CLIENT);
    }

    private void recordLogin(Session session, PlayerConnection connection, String username, @Nullable UUID uuid) {
        AttributesBuilder builder = Attributes.builder().put(Fields.USERNAME, LoginStartParser.attributeName(username));
        if (uuid != null) {
            builder.put(Fields.CLIENT_UUID, uuid.toString());
        }
        ClientUuidKind.of(username, uuid).ifPresent(kind -> builder.put(Fields.CLIENT_UUID_KIND, kind));
        session.record("login", geoAttributes(geoOf(connection), builder.build()));
    }

    /** Only admitted attempts are counted; the login itself was recorded when its LoginStart arrived. */
    private void onConfiguration(AsyncPlayerConfigurationEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.forConnection(player.getPlayerConnection());
        sessions.touch(session);
        Geo located = geoOf(player.getPlayerConnection());
        if (!sessions.admit(session)) {
            player.kick(SERVER_FULL);
            return;
        }
        if (!session.silent()) {
            telemetry.login(located.countryOrUnknown());
        }
        event.setSpawningInstance(spawnWorld);
    }

    private void onPing(ServerListPingEvent event) {
        if (event.getConnection() != null) {
            sessions.touch(sessions.forConnection(event.getConnection()));
        }
        if (simulation != null) {
            event.setStatus(simulation.status(sessions.admittedCount()));
            return;
        }
        event.setStatus(Status.builder()
                .description(Component.text(config.motd()))
                .playerInfo(sessions.admittedCount(), config.maxPlayers())
                .build());
    }

    private void onCommand(PlayerCommandEvent event) {
        Session session = sessions.forConnection(event.getPlayer().getPlayerConnection());
        sessions.touch(session);
        String raw = event.getCommand();
        String name = CommandNormalizer.name(raw);
        String counted = CommandNormalizer.normalize(raw);
        // Every AuthMe form carries a password, so none of them is recorded in full, with or without the simulation.
        boolean secret = name.equals("login") || name.equals("l") || name.equals("register") || name.equals("reg")
                || Simulation.isAuthCommand(name);
        boolean simulated = simulation != null;

        if (!session.silent()) {
            telemetry.command(counted);
        }
        session.record("command", Attributes.builder()
                .put(Fields.COMMAND, counted)
                .put(Fields.TEXT, secret ? name : truncate(raw, TEXT_LIMIT))
                .build());
        recordPayloads(session, raw, PayloadSource.COMMAND);
        if (simulated) {
            Interaction.ofCommand(raw).ifPresent(kind -> onInteraction(kind, event.getPlayer()));
        }

        if (simulated && !secret) {
            // The registered Paper commands answer, or the unknown-command callback does.
            return;
        }
        event.setCancelled(true);
        event.getPlayer().sendMessage(Component.text(reply(name)));
    }

    /** Counts a simulation interaction of a visitor, unless the source is silent (the self-check or an internal one). */
    private void onInteraction(Interaction kind, Player visitor) {
        Session session = sessions.forConnection(visitor.getPlayerConnection());
        if (!session.silent()) {
            telemetry.interaction(kind);
        }
    }

    private void onChat(PlayerChatEvent event) {
        Session session = sessions.forConnection(event.getPlayer().getPlayerConnection());
        sessions.touch(session);
        String text = event.getRawMessage();

        if (!session.silent()) {
            telemetry.chatMessage();
        }
        session.record("chat", Attributes.builder().put(Fields.TEXT, truncate(text, TEXT_LIMIT)).build());
        recordPayloads(session, text, PayloadSource.CHAT);

        if (simulation != null) {
            simulation.onVisitorChat(event.getPlayer(), text);
        }
        event.setCancelled(true);
    }

    private void onPluginMessage(PlayerPluginMessageEvent event) {
        if (!BRAND_CHANNEL.equals(event.getIdentifier())) {
            return;
        }
        Session session = sessions.forConnection(event.getPlayer().getPlayerConnection());
        sessions.touch(session);
        String raw = ClientBrand.decode(event.getMessage());

        if (!session.silent()) {
            telemetry.clientBrand(BrandNormalizer.normalize(raw));
        }
        session.record("client_brand", Attributes.builder()
                .put(Fields.CLIENT_BRAND, truncate(raw, BRAND_LIMIT))
                .build());
    }

    private void onPlayPacket(PlayerPacketEvent event) {
        Object packet = event.getPacket();
        boolean keepAlive = packet instanceof ClientKeepAlivePacket
                || packet instanceof ClientPongPacket
                || packet instanceof ClientTickEndPacket;
        if (!keepAlive) {
            sessions.touch(sessions.forConnection(event.getPlayer().getPlayerConnection()));
        }
    }

    private void recordPayloads(Session session, String text, PayloadSource source) {
        if (session.silent()) {
            return;
        }
        for (PayloadKind kind : PayloadDetector.detect(text)) {
            telemetry.payload(kind, source);
            session.record("payload", Attributes.builder()
                    .put(Fields.PAYLOAD_KIND, kind.contractName())
                    .put(Fields.PAYLOAD_SOURCE, source.contractName())
                    .build());
        }
    }

    private Geo geoOf(PlayerConnection connection) {
        return geoOf(remote(connection));
    }

    private Geo geoOf(@Nullable SocketAddress socket) {
        if (!(socket instanceof InetSocketAddress address) || address.getAddress() == null) {
            return Geo.NONE;
        }
        return geo.lookup(address.getAddress());
    }

    /**
     * Answers a legacy server list ping that is the first read of an accepted socket. The request is recorded as a
     * handshake with intent {@code legacy}; the answer carries the status values of the same instant.
     */
    byte[] answerLegacy(LegacyRecognition.Kind kind, SocketChannel channel, SocketAddress remote) {
        Session session = sessions.forChannel(channel, remote);
        sessions.touch(session);
        Geo located = geoOf(remote);
        if (!session.silent()) {
            telemetry.handshake(LEGACY_INTENT, LEGACY_INTENT, located.countryOrUnknown());
            session.record("handshake", geoAttributes(located, Attributes.builder()
                    .put(Fields.CLIENT_ADDRESS, Sessions.addressOf(remote))
                    .put(Fields.INTENT, LEGACY_INTENT)
                    .put(Fields.PING_KIND, kind.contractName())
                    .build()));
        }
        int admitted = sessions.admittedCount();
        if (simulation != null) {
            return simulation.legacyPing(kind == LegacyRecognition.Kind.BETA, admitted);
        }
        return kind == LegacyRecognition.Kind.BETA
                ? LegacyPing.betaResponse(config.motd(), admitted, config.maxPlayers())
                : LegacyPing.legacyResponse(ServerFacts.defaults(), config.motd(), admitted, config.maxPlayers());
    }

    private static @Nullable InetSocketAddress remote(PlayerConnection connection) {
        SocketAddress address = connection.getRemoteAddress();
        return address instanceof InetSocketAddress inet ? inet : null;
    }

    private static String clientAddress(PlayerConnection connection) {
        InetSocketAddress address = remote(connection);
        return address == null || address.getAddress() == null ? "unknown" : address.getAddress().getHostAddress();
    }

    private static Attributes geoAttributes(Geo located, Attributes base) {
        AttributesBuilder builder = base.toBuilder();
        if (located.country() != null) {
            builder.put(Fields.GEO_COUNTRY, located.country());
        }
        if (located.asn() != null) {
            builder.put(Fields.GEO_ASN, located.asn());
        }
        if (located.asOrganization() != null) {
            builder.put(Fields.GEO_AS_ORG, located.asOrganization());
        }
        return builder.build();
    }

    private static String intentName(ClientHandshakePacket.Intent intent) {
        return switch (intent) {
            case STATUS -> "status";
            case LOGIN -> "login";
            case TRANSFER -> "transfer";
            default -> "unknown";
        };
    }

    private static boolean isValidUsername(String username) {
        return username.matches("[A-Za-z0-9_]{3,16}");
    }

    private static String reply(String name) {
        return switch (name) {
            case "pl", "plugins" -> "Server Plugins (0):";
            case "op" -> "You do not have permission to use this command.";
            case "help" -> "--- Help ---";
            case "login" -> "Logged in successfully.";
            case "register" -> "Registered successfully.";
            default -> "Unknown or incomplete command, see below for error";
        };
    }

    private static String truncate(String text, int limit) {
        return text.length() <= limit ? text : text.substring(0, limit);
    }
}
