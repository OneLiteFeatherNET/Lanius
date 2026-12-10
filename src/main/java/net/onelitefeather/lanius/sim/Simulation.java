package net.onelitefeather.lanius.sim;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.minestom.server.MinecraftServer;
import net.minestom.server.ServerProcess;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;
import net.minestom.server.event.GlobalEventHandler;
import net.minestom.server.event.inventory.InventoryPreClickEvent;
import net.minestom.server.event.player.PlayerDisconnectEvent;
import net.minestom.server.event.player.PlayerSpawnEvent;
import net.minestom.server.event.player.PlayerUseItemEvent;
import net.minestom.server.instance.Instance;
import net.minestom.server.inventory.Inventory;
import net.minestom.server.inventory.InventoryType;
import net.minestom.server.item.ItemStack;
import net.minestom.server.item.Material;
import net.minestom.server.network.packet.server.ServerPacket;
import net.minestom.server.network.packet.server.common.PluginMessagePacket;
import net.minestom.server.network.packet.server.play.PlayerInfoRemovePacket;
import net.minestom.server.network.packet.server.play.PlayerInfoUpdatePacket;
import net.minestom.server.ping.Status;
import net.minestom.server.scoreboard.Sidebar;
import net.minestom.server.timer.TaskSchedule;
import net.onelitefeather.lanius.sim.chat.ChatFormat;
import net.onelitefeather.lanius.sim.chat.ChatLines;
import net.onelitefeather.lanius.sim.chat.ChatScheduler;
import net.onelitefeather.lanius.sim.chat.ReactionEngine;
import net.onelitefeather.lanius.sim.lobby.LobbyNpc;
import net.onelitefeather.lanius.sim.lobby.LobbyWorld;
import net.onelitefeather.lanius.sim.lobby.NpcWalker;
import net.onelitefeather.lanius.sim.paper.LegacyPing;
import net.onelitefeather.lanius.sim.paper.PaperCommands;
import net.onelitefeather.lanius.sim.paper.QueryServer;
import net.onelitefeather.lanius.sim.paper.RosterView;
import net.onelitefeather.lanius.sim.paper.ServerFacts;
import net.onelitefeather.lanius.sim.paper.SimulatedPlugin;
import net.onelitefeather.lanius.sim.population.FakeIdentity;
import net.onelitefeather.lanius.sim.population.FakeIdentityPool;
import net.onelitefeather.lanius.sim.population.Population;
import net.onelitefeather.lanius.sim.population.Rank;
import net.onelitefeather.lanius.sim.population.Restart;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

/**
 * The simulated Paper network around the honeypot: fake players, the lobby, chat, the server selector and the
 * commands. Fake players are shown to visitors through packets and lobby entities only. None of them is a connection,
 * so nothing here writes telemetry, takes an admission slot or reaches the session code. The only record this class
 * causes is none: a query is logged by the honeypot's listener.
 *
 * <p>All state is changed on the server tick, except the status snapshot that the ping reads from another thread.
 */
public final class Simulation {

    /** The settings of the simulation, copied from the configuration. */
    public record Settings(String serverName, String motd, int displayMax, int fakeMin, int fakeMax,
                           ZoneId zone, long seed, int paperBuild) {
    }

    /** Receives one counted interaction of a visitor. The simulation knows no sessions; the integrator decides. */
    public interface InteractionSink {
        void interaction(Interaction kind, Player visitor);
    }

    static final int STEP_TICKS = 20;
    static final int LIVING_TICKS = 100;
    static final int LOBBY_NPCS = 25;
    /** The smallest regular pool; the pool grows with the seats, six names per seat (see {@link #poolSize}). */
    static final int POOL_SIZE = 180;
    static final int NAMES_PER_SEAT = 6;
    static final int SAMPLE_SIZE = 12;
    static final long SELECTOR_DELAY_MILLIS = 1_000L;
    static final String SELECTOR_TITLE = "Server-Auswahl";
    static final String FULL_TEXT = "Der Server ist gerade voll. Bitte versuche es später erneut.";
    static final String VISITOR_RANK = "Spieler";
    static final String COMMIT_HASH = "3f9c2a1";

    /**
     * The plugin channels a visitor is told about after login: only those with public evidence in design.md of
     * deepen-paper-simulation. WorldEdit registers its CUI channel; no other simulated plugin does.
     */
    static final List<String> REGISTERED_CHANNELS = List.of("worldedit:cui");
    private static final String REGISTER_CHANNEL = "minecraft:register";

    private static final String FAVICON = "/lanius/favicon.png";
    private static final Map<Integer, String> SELECTOR_SLOTS = Map.of(
            11, "Survival", 13, "Bedwars", 15, "SkyBlock", 22, "Creative");

    private final ServerProcess process;
    private final Settings settings;
    private final Clock clock;
    private final IntSupplier admitted;
    private final InteractionSink interactions;
    private final FakeIdentityPool pool;
    private final Population population;
    private final ChatScheduler chat;
    private final ReactionEngine reactions;
    private final Random random;
    private final LobbyWorld lobby;
    private final ServerFacts facts;
    private final byte[] favicon;
    private final Map<String, LobbyNpc> npcs = new HashMap<>();
    private final Map<UUID, Visitor> visitors = new HashMap<>();
    private final PriorityQueue<Pending> pending = new PriorityQueue<>(Comparator.comparingLong(Pending::atMillis));
    private volatile List<RosterView.RosterEntry> fakeEntries = List.of();
    private long tick;

    private Simulation(ServerProcess process, Settings settings, Clock clock, IntSupplier admitted,
                       InteractionSink interactions, Restart restart) {
        this.process = process;
        this.settings = settings;
        this.clock = clock;
        this.admitted = admitted;
        this.interactions = interactions;
        long seed = settings.seed();
        this.pool = new FakeIdentityPool(seed, poolSize(settings.fakeMax()));
        this.random = new Random(seed);
        this.population = new Population(pool, clock, settings.zone(), seed, settings.fakeMin(), settings.fakeMax(),
                restart);
        this.chat = new ChatScheduler(new Random(seed ^ 0xC4A7L));
        this.reactions = new ReactionEngine(new Random(seed ^ 0x2EACL), ChatLines.builtIn());
        this.lobby = LobbyWorld.create(process.instance(), seed, settings.serverName());
        this.facts = new ServerFacts(MinecraftServer.VERSION_NAME, MinecraftServer.PROTOCOL_VERSION,
                settings.paperBuild(), COMMIT_HASH, settings.serverName());
        this.favicon = loadFavicon();
    }

    /**
     * Starts the simulation on {@code process}: sets the Paper brand, fills the population to its current target,
     * generates the lobby and registers the commands, the events and the tick task. Interactions of visitors are
     * reported to {@code interactions}.
     */
    public static Simulation start(ServerProcess process, Settings settings, Clock clock, IntSupplier admitted,
                                   InteractionSink interactions) {
        return start(process, settings, clock, admitted, interactions, Restart.disabled());
    }

    /** As {@link #start(ServerProcess, Settings, Clock, IntSupplier, InteractionSink)}, with the daily restart's ramp. */
    public static Simulation start(ServerProcess process, Settings settings, Clock clock, IntSupplier admitted,
                                   InteractionSink interactions, Restart restart) {
        MinecraftServer.setBrandName("Paper");
        Simulation simulation = new Simulation(process, settings, clock, admitted, interactions, restart);
        simulation.register();
        return simulation;
    }

    /** The size of the identity pool for {@code fakeMax} seats: at least {@link #POOL_SIZE}, six names per seat. */
    static int poolSize(int fakeMax) {
        return Math.max(POOL_SIZE, NAMES_PER_SEAT * fakeMax);
    }

    /** Whether a command is one of the AuthMe forms, which the honeypot answers itself and never stores in full. */
    public static boolean isAuthCommand(String name) {
        return SimulatedPlugin.all().stream()
                .flatMap(plugin -> plugin.commands().stream())
                .filter(spec -> spec.access() == SimulatedPlugin.Access.AUTH)
                .anyMatch(spec -> spec.name().equals(name) || spec.aliases().contains(name));
    }

    /** The lobby instance that visitors spawn in. */
    public Instance lobbyInstance() {
        return lobby.instance();
    }

    /** The status for a server list ping: fake players plus admitted real players, a sample of fake names. */
    public Status status(int admittedCount) {
        Instant now = clock.instant();
        List<String> sample = population.pingSample(now, SAMPLE_SIZE).stream()
                .map(FakeIdentity::name)
                .toList();
        return ServerStatus.build(facts, Component.text(settings.motd()), favicon,
                population.onlineAt(now).size() + admittedCount, settings.displayMax(), sample);
    }

    /**
     * The answer to a legacy server list ping at the clock: the same MOTD, online count and maximum as {@link #status},
     * in the beta form or the 1.4 to 1.6 form.
     */
    public byte[] legacyPing(boolean beta, int admittedCount) {
        int online = population.onlineAt(clock.instant()).size() + admittedCount;
        return beta
                ? LegacyPing.betaResponse(settings.motd(), online, settings.displayMax())
                : LegacyPing.legacyResponse(facts, settings.motd(), online, settings.displayMax());
    }

    /** The number of online fake players at the clock. */
    public int fakeCount() {
        return population.onlineAt(clock.instant()).size();
    }

    /** Starts the GameSpy4 query on {@code port}; {@code listener} decides what is recorded. */
    public QueryServer openQuery(int port, QueryServer.QueryListener listener) {
        QueryServer query = new QueryServer(facts, this::rosterView, settings.motd(), port, listener);
        try {
            query.start();
        } catch (IOException e) {
            throw new UncheckedIOException("LANIUS_QUERY_PORT " + port + " cannot be bound", e);
        }
        return query;
    }

    /** A visitor's own chat: shown only to that visitor, then the scripted reactions. */
    public void onVisitorChat(Player visitor, String text) {
        Visitor state = visitors.get(visitor.getUuid());
        if (state == null) {
            return;
        }
        if (ReactionEngine.namesOnlineFake(text, fakeNames())) {
            interactions.interaction(Interaction.MENTION, visitor);
        }
        String name = visitor.getUsername();
        visitor.sendMessage(ChatFormat.chat(VISITOR_RANK, NamedTextColor.GRAY, name, text));
        long now = clock.millis();
        schedule(state.uuid, reactions.onVisitorChat(name, text, now, fakeNames(), staffNames()), true);
    }

    private void register() {
        lobby.setTimeFrom(clock.instant());
        refreshSnapshot();
        GlobalEventHandler events = process.eventHandler();
        events.addListener(PlayerSpawnEvent.class, this::onSpawn);
        events.addListener(PlayerDisconnectEvent.class, this::onDisconnect);
        events.addListener(PlayerUseItemEvent.class, this::onUseItem);
        events.addListener(InventoryPreClickEvent.class, this::onClick);
        new PaperCommands(facts, this::rosterView, this::teleportToSpawn, whisperSink(),
                new Random(settings.seed() ^ 0xC0DEL)).register(process.command());
        process.scheduler().buildTask(this::tick).repeat(TaskSchedule.tick(1)).schedule();
    }

    private void tick() {
        tick++;
        runDue();
        long now = clock.millis();
        for (Map.Entry<String, LobbyNpc> entry : npcs.entrySet()) {
            LobbyNpc npc = entry.getValue();
            npc.step(now, nearestVisitorTo(npc.getPosition()));
        }
        if (tick % STEP_TICKS == 0) {
            lobby.correctDrift(clock.instant());
            populationStep();
            lobbyNpcSync();
            chatStep(now);
        }
        if (tick % LIVING_TICKS == 0) {
            living();
        }
    }

    private void populationStep() {
        for (Population.Change change : population.step()) {
            if (change.joined()) {
                announceJoin(change.who());
            } else {
                announceQuit(change.who());
            }
        }
        refreshSnapshot();
    }

    private void announceJoin(FakeIdentity who) {
        int latency = population.online().stream()
                .filter(fake -> fake.identity().equals(who))
                .findFirst()
                .map(Population.OnlineFake::latencyMs)
                .orElse(60);
        sendToVisitors(new PlayerInfoUpdatePacket(EnumSet.of(
                PlayerInfoUpdatePacket.Action.ADD_PLAYER,
                PlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                PlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
                PlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
                PlayerInfoUpdatePacket.Action.UPDATE_LIST_ORDER), List.of(entry(who, latency))));
        broadcastToVisitors(ChatFormat.join(who.name()));
    }

    private void announceQuit(FakeIdentity who) {
        sendToVisitors(new PlayerInfoRemovePacket(who.uuid()));
        broadcastToVisitors(ChatFormat.quit(who.name()));
    }

    /** Keeps the first {@link #LOBBY_NPCS} online fake players rendered in the lobby, in join order. */
    private void lobbyNpcSync() {
        List<Population.OnlineFake> online = population.online();
        Set<String> wanted = new HashSet<>();
        for (Population.OnlineFake fake : online.subList(0, Math.min(LOBBY_NPCS, online.size()))) {
            wanted.add(key(fake.identity()));
        }
        for (String name : new ArrayList<>(npcs.keySet())) {
            if (!wanted.contains(name)) {
                npcs.remove(name).remove();
            }
        }
        for (Population.OnlineFake fake : online) {
            if (wanted.contains(key(fake.identity())) && !npcs.containsKey(key(fake.identity()))) {
                spawnNpc(fake.identity());
            }
        }
    }

    private void spawnNpc(FakeIdentity who) {
        LobbyNpc npc = new LobbyNpc(who.uuid(), who.name(), who.skin());
        List<Pos> waypoints = lobby.waypoints();
        npc.attach(new NpcWalker(waypoints, new Random(settings.seed() ^ who.uuid().getLeastSignificantBits())));
        npcs.put(key(who), npc);
        npc.setInstance(lobby.instance(), waypoints.get(random.nextInt(waypoints.size())));
    }

    private void chatStep(long now) {
        Optional<ChatScheduler.Line> line = chat.next(now, population.count(), fakeNames(), staffNames().stream().toList());
        line.ifPresent(this::say);
    }

    private void say(ChatScheduler.Line line) {
        if (line.broadcast()) {
            broadcastToVisitors(ChatFormat.broadcast(settings.serverName(), line.text()));
            return;
        }
        Rank rank = rankOf(line.speaker());
        broadcastToVisitors(ChatFormat.chat(rank.prefix(), rank.color(), line.speaker(), line.text()));
    }

    /** Every 5 seconds: latencies, tab header and footer, sidebar counts and weather. */
    private void living() {
        refreshSnapshot();
        List<RosterView.RosterEntry> fakes = fakeEntries;
        if (!fakes.isEmpty()) {
            List<PlayerInfoUpdatePacket.Entry> latencies = population.online().stream()
                    .map(fake -> entry(fake.identity(), fake.latencyMs()))
                    .toList();
            sendToVisitors(new PlayerInfoUpdatePacket(PlayerInfoUpdatePacket.Action.UPDATE_LATENCY, latencies));
        }
        int online = onlineCount();
        for (Visitor visitor : visitors.values()) {
            visitor.sidebar.updateLineContent("online", Component.text("Online: " + online));
            visitor.player.sendPlayerListHeaderAndFooter(
                    Component.text(settings.serverName() + " • Netzwerk"),
                    Component.text("Online: " + online + "/" + settings.displayMax() + "   TPS: 20.0"));
        }
        lobby.tickWeather(random);
    }

    private void onSpawn(PlayerSpawnEvent event) {
        if (!event.isFirstSpawn()) {
            return;
        }
        Player player = event.getPlayer();
        Visitor visitor = new Visitor(player.getUuid(), player, sidebar(player));
        visitors.put(player.getUuid(), visitor);
        player.setGameMode(GameMode.ADVENTURE);
        player.setRespawnPoint(lobby.spawn());
        player.teleport(lobby.spawn());
        player.sendPacket(new PlayerInfoUpdatePacket(EnumSet.of(
                PlayerInfoUpdatePacket.Action.ADD_PLAYER,
                PlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                PlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
                PlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
                PlayerInfoUpdatePacket.Action.UPDATE_LIST_ORDER), population.online().stream()
                .map(fake -> entry(fake.identity(), fake.latencyMs()))
                .toList()));
        player.sendPacket(new PluginMessagePacket(REGISTER_CHANNEL,
                String.join("\0", REGISTERED_CHANNELS).getBytes(StandardCharsets.UTF_8)));
        player.getInventory().setItemStack(0, ItemStack.of(Material.COMPASS)
                .withCustomName(Component.text("Server-Auswahl")));
        visitor.sidebar.addViewer(player);
        player.sendPlayerListHeaderAndFooter(
                Component.text(settings.serverName() + " • Netzwerk"),
                Component.text("Online: " + onlineCount() + "/" + settings.displayMax() + "   TPS: 20.0"));
        schedule(visitor.uuid, reactions.onVisitorJoin(player.getUsername(), clock.millis(), fakeNames()), false);
    }

    private void onDisconnect(PlayerDisconnectEvent event) {
        Visitor visitor = visitors.remove(event.getPlayer().getUuid());
        if (visitor != null) {
            visitor.sidebar.removeViewer(event.getPlayer());
        }
    }

    private void onUseItem(PlayerUseItemEvent event) {
        if (event.getItemStack().material() != Material.COMPASS) {
            return;
        }
        Visitor visitor = visitors.get(event.getPlayer().getUuid());
        if (visitor == null) {
            return;
        }
        visitor.menu = selector();
        event.getPlayer().openInventory(visitor.menu);
    }

    /** Item moves are cancelled everywhere. A click in the selector shows the full message after a second. */
    private void onClick(InventoryPreClickEvent event) {
        event.setCancelled(true);
        Visitor visitor = visitors.get(event.getPlayer().getUuid());
        if (visitor == null || visitor.menu == null || event.getInventory() != visitor.menu) {
            return;
        }
        String server = SELECTOR_SLOTS.get(event.getSlot());
        if (server == null) {
            return;
        }
        visitor.player.sendMessage(Component.text("Verbinde zu " + server + "…"));
        UUID uuid = visitor.uuid;
        pending.add(new Pending(clock.millis() + SELECTOR_DELAY_MILLIS, () -> {
            Visitor waiting = visitors.get(uuid);
            if (waiting != null) {
                waiting.player.sendMessage(Component.text(FULL_TEXT));
                waiting.player.closeInventory();
                waiting.menu = null;
            }
        }));
    }

    private Inventory selector() {
        Inventory menu = new Inventory(InventoryType.CHEST_3_ROW, Component.text(SELECTOR_TITLE));
        Map<String, Material> icons = Map.of("Survival", Material.DIAMOND_SWORD, "Bedwars", Material.RED_BED,
                "SkyBlock", Material.GRASS_BLOCK, "Creative", Material.BRICKS);
        for (Map.Entry<Integer, String> slot : SELECTOR_SLOTS.entrySet()) {
            menu.setItemStack(slot.getKey(), ItemStack.of(icons.get(slot.getValue()))
                    .withCustomName(Component.text(slot.getValue())));
        }
        return menu;
    }

    private Sidebar sidebar(Player player) {
        Sidebar sidebar = new Sidebar(Component.text(settings.serverName()));
        sidebar.createLine(new Sidebar.ScoreboardLine("online", Component.text("Online: " + onlineCount()), 4));
        sidebar.createLine(new Sidebar.ScoreboardLine("rank", Component.text("Rang: " + VISITOR_RANK), 3));
        sidebar.createLine(new Sidebar.ScoreboardLine("coins", Component.text("Coins: " + coinsOf(player)), 2));
        sidebar.createLine(new Sidebar.ScoreboardLine("web", Component.text("/discord"), 1));
        return sidebar;
    }

    private int coinsOf(Player player) {
        return new Random(settings.seed() ^ player.getUuid().getLeastSignificantBits()).nextInt(9_000) + 100;
    }

    private void teleportToSpawn(Player player) {
        player.teleport(lobby.spawn());
    }

    private PaperCommands.WhisperSink whisperSink() {
        return new PaperCommands.WhisperSink() {
            @Override
            public void whisper(Player from, String target, String text) {
                if (isOnlineFake(target)) {
                    interactions.interaction(Interaction.WHISPER, from);
                }
                from.sendMessage(ChatFormat.whisperTo(target, text));
                Visitor state = visitors.get(from.getUuid());
                if (state != null) {
                    schedule(state.uuid, reactions.onVisitorWhisper(from.getUsername(), target, text,
                            clock.millis(), new HashSet<>(fakeNames())), true);
                }
            }

            @Override
            public void reply(Player from, String text) {
                // No conversation is kept: a reply has no target to answer.
            }
        };
    }

    /** Schedules the messages of a visitor; {@code countAsReply} is false for join greetings, which are not replies. */
    private void schedule(UUID visitor, List<ReactionEngine.Scheduled> scheduled, boolean countAsReply) {
        for (ReactionEngine.Scheduled reply : scheduled) {
            pending.add(new Pending(reply.atMillis(), () -> deliver(visitor, reply, countAsReply)));
        }
    }

    private void deliver(UUID visitor, ReactionEngine.Scheduled reply, boolean countAsReply) {
        Visitor target = visitors.get(visitor);
        if (reply.whisper()) {
            if (target != null) {
                target.player.sendMessage(ChatFormat.whisperFrom(reply.speaker(), reply.text()));
            }
        } else {
            Rank rank = rankOf(reply.speaker());
            broadcastToVisitors(ChatFormat.chat(rank.prefix(), rank.color(), reply.speaker(), reply.text()));
        }
        if (countAsReply && target != null) {
            interactions.interaction(Interaction.REPLY, target.player);
        }
    }

    private void runDue() {
        long now = clock.millis();
        while (!pending.isEmpty() && pending.peek().atMillis() <= now) {
            pending.poll().action().run();
        }
    }

    private void refreshSnapshot() {
        List<RosterView.RosterEntry> entries = population.online().stream()
                .map(fake -> new RosterView.RosterEntry(fake.identity().name(), fake.identity().rank().prefix(),
                        fake.identity().rank().color(), fake.identity().rank().staff(), fake.afk(),
                        fake.latencyMs()))
                .sorted(Comparator.comparingInt((RosterView.RosterEntry e) -> rankOrder(e.name()))
                        .thenComparing(RosterView.RosterEntry::name))
                .toList();
        fakeEntries = List.copyOf(entries);
    }

    private RosterView rosterView() {
        return new RosterView() {
            @Override
            public int online() {
                return onlineCount();
            }

            @Override
            public int max() {
                return settings.displayMax();
            }

            @Override
            public List<RosterView.RosterEntry> entries() {
                List<RosterView.RosterEntry> all = new ArrayList<>(fakeEntries);
                for (Player player : process.connection().getOnlinePlayers()) {
                    all.add(new RosterView.RosterEntry(player.getUsername(), VISITOR_RANK, NamedTextColor.GRAY,
                            false, false, player.getLatency()));
                }
                return List.copyOf(all);
            }
        };
    }

    private int onlineCount() {
        return fakeEntries.size() + admitted.getAsInt();
    }

    /** The names of the online fake players, in join order. */
    public List<String> fakeNames() {
        return fakeEntries.stream().map(RosterView.RosterEntry::name).toList();
    }

    /** Whether a fake player with this name is online; the match ignores case, as the reactions do. */
    private boolean isOnlineFake(String name) {
        return fakeEntries.stream().anyMatch(entry -> entry.name().equalsIgnoreCase(name));
    }

    private Set<String> staffNames() {
        return fakeEntries.stream().filter(RosterView.RosterEntry::staff)
                .map(RosterView.RosterEntry::name).collect(Collectors.toSet());
    }

    private Rank rankOf(String name) {
        FakeIdentity identity = pool.byName(name);
        return identity == null ? Rank.PLAYER : identity.rank();
    }

    private int rankOrder(String name) {
        return rankOf(name).sortOrder();
    }

    private void broadcastToVisitors(Component message) {
        for (Player player : process.connection().getOnlinePlayers()) {
            player.sendMessage(message);
        }
    }

    private void sendToVisitors(ServerPacket packet) {
        for (Player player : process.connection().getOnlinePlayers()) {
            player.sendPacket(packet);
        }
    }

    private Pos nearestVisitorTo(Pos from) {
        Pos nearest = null;
        double best = Double.MAX_VALUE;
        for (Player player : process.connection().getOnlinePlayers()) {
            if (player.getInstance() != lobby.instance()) {
                continue;
            }
            double distance = from.distance(player.getPosition());
            if (distance < best) {
                best = distance;
                nearest = player.getPosition();
            }
        }
        return nearest;
    }

    private static PlayerInfoUpdatePacket.Entry entry(FakeIdentity who, int latency) {
        Rank rank = who.rank();
        Component display = Component.text("[" + rank.prefix() + "] ", rank.color())
                .append(Component.text(who.name()));
        return new PlayerInfoUpdatePacket.Entry(who.uuid(), who.name(), List.of(), true, latency,
                GameMode.SURVIVAL, display, null, rank.sortOrder(), true);
    }

    private static String key(FakeIdentity identity) {
        return identity.name().toLowerCase(Locale.ROOT);
    }

    private static byte[] loadFavicon() {
        try (InputStream in = Simulation.class.getResourceAsStream(FAVICON)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + FAVICON);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A visitor's state: the player, the sidebar and the open selector. */
    private static final class Visitor {
        private final UUID uuid;
        private final Player player;
        private final Sidebar sidebar;
        private Inventory menu;

        Visitor(UUID uuid, Player player, Sidebar sidebar) {
            this.uuid = uuid;
            this.player = player;
            this.sidebar = sidebar;
        }
    }

    private record Pending(long atMillis, Runnable action) {
    }
}
