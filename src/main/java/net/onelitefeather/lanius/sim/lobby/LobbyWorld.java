package net.onelitefeather.lanius.sim.lobby;

import net.kyori.adventure.nbt.BinaryTag;
import net.kyori.adventure.nbt.CompoundBinaryTag;
import net.kyori.adventure.nbt.ListBinaryTag;
import net.kyori.adventure.nbt.StringBinaryTag;
import net.minestom.server.coordinate.BlockVec;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.instance.Clock;
import net.minestom.server.instance.Instance;
import net.minestom.server.instance.InstanceContainer;
import net.minestom.server.instance.InstanceManager;
import net.minestom.server.instance.Weather;
import net.minestom.server.instance.block.Block;
import net.minestom.server.instance.generator.GenerationUnit;
import net.minestom.server.registry.RegistryKey;
import net.minestom.server.world.DimensionType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * The spawn lobby of the honeypot. It is generated in code from a seed in one shared {@link InstanceContainer}; no
 * world file is involved. Layout: a 64 by 64 plaza of stone bricks, grass and polished andesite paths, a fountain on
 * the spawn axis, four portal houses (Survival, Bedwars, SkyBlock, Creative) with doors facing the plaza, lanterns,
 * trees and benches, signs with the server name, rules and the Discord command, barrier walls at the edge, and a day
 * cycle that follows the wall clock.
 *
 * <p>The layout is a map from cells to blocks. The generator paints it into every chunk the lobby needs, so a chunk
 * that is unloaded and loaded again gets the same blocks.
 */
public final class LobbyWorld {

    /** Spawn point of visitors: on the path, feet at y 64. */
    static final Pos SPAWN = new Pos(0.5, 64, 8.5);
    /** Sign with the server name. */
    static final Pos SIGN_SERVER_NAME = new Pos(-2, 64, -4);
    /** Sign with the rules. */
    static final Pos SIGN_RULES = new Pos(2, 64, -4);
    /** Sign that points to the Discord command. The honeypot advertises no website. */
    static final Pos SIGN_WEBSITE = new Pos(-2, 64, 4);

    /** Portal houses: name and centre (x, z). The door faces the plaza centre. */
    private static final Map<String, int[]> HOUSES = Map.of(
            "Survival", new int[] {-18, -18},
            "Bedwars", new int[] {18, -18},
            "SkyBlock", new int[] {-18, 18},
            "Creative", new int[] {18, 18});

    private static final RegistryKey<DimensionType> OVERWORLD = RegistryKey.of("overworld");
    private static final int GROUND_Y = 63;
    private static final int FLOOR_Y = 64;
    private static final int PLAZA_MIN = -32;
    private static final int PLAZA_MAX = 31;
    private static final int BARRIER_MIN = -33;
    private static final int BARRIER_MAX = 32;
    private static final int BARRIER_TOP = 75;
    /** Wall-clock milliseconds per lobby time unit: a vanilla tick is 50 ms, at a quarter of the rate it is 200 ms. */
    private static final long MILLIS_PER_GAME_TIME_UNIT = 200L;
    private static final long DAY_LENGTH_TICKS = 24_000L;
    /** The vanilla day cycle, so the client interpolates the time; a lobby day lasts about 80 minutes. */
    private static final float DAY_CYCLE_RATE = 0.25f;
    /** Largest difference, in lobby time units, tolerated before the time is set again from the wall clock. */
    static final long MAX_DRIFT_UNITS = 20;
    private static final int RAIN_START_ONE_IN = 600;
    private static final int RAIN_STOP_ONE_IN = 300;
    private static final int CHUNK_MIN = -3;
    private static final int CHUNK_MAX = 2;

    private final InstanceContainer instance;
    private final Map<Cell, Block> layout;
    private final List<Pos> waypoints;

    private LobbyWorld(InstanceContainer instance, Map<Cell, Block> layout, List<Pos> waypoints) {
        this.instance = instance;
        this.layout = layout;
        this.waypoints = waypoints;
    }

    /**
     * Creates the lobby in a new instance and loads the chunks around it.
     *
     * @param instances the instance manager of the server process
     * @param seed      the seed; the same seed gives the same blocks
     */
    public static LobbyWorld create(InstanceManager instances, long seed, String serverName) {
        Map<Cell, Block> layout = layout(seed, serverName);
        InstanceContainer container = instances.createInstanceContainer(OVERWORLD);
        container.setGenerator(unit -> paint(unit, layout));
        for (int cx = CHUNK_MIN; cx <= CHUNK_MAX; cx++) {
            for (int cz = CHUNK_MIN; cz <= CHUNK_MAX; cz++) {
                container.loadChunk(cx, cz).join();
            }
        }
        Clock clock = container.defaultClock();
        if (clock != null) {
            clock.rate(DAY_CYCLE_RATE);
        }
        return new LobbyWorld(container, layout, walkableWaypoints(layout));
    }

    public Instance instance() {
        return instance;
    }

    public Pos spawn() {
        return SPAWN;
    }

    /** Sets the lobby time of day from the wall clock. Call it once, at boot. */
    public void setTimeFrom(Instant now) {
        instance.setTime(timeOfDay(now));
    }

    /**
     * Sets the lobby time again only if it has drifted more than {@link #MAX_DRIFT_UNITS} from the wall clock. The
     * vanilla clock keeps the time between calls, so a call sends no time packet in the normal case. Call it once a
     * second.
     */
    public void correctDrift(Instant now) {
        long expected = timeOfDay(now);
        if (drift(instance.getTime(), expected) > MAX_DRIFT_UNITS) {
            instance.setTime(expected);
        }
    }

    /** The distance between two lobby times of day, the short way round the day. */
    static long drift(long actual, long expected) {
        long half = DAY_LENGTH_TICKS / 2;
        return Math.abs(Math.floorMod(actual - expected + half, DAY_LENGTH_TICKS) - half);
    }

    /**
     * The lobby time of day for an instant: the Unix epoch in game ticks at a quarter of the vanilla rate, modulo one
     * day. A pod at any start time writes the same value at the same instant.
     */
    static long timeOfDay(Instant now) {
        return Math.floorMod(Math.floorDiv(now.toEpochMilli(), MILLIS_PER_GAME_TIME_UNIT), DAY_LENGTH_TICKS);
    }

    /** Walkable points on the paths and next to the buildings and benches. */
    public List<Pos> waypoints() {
        return waypoints;
    }

    /** The open door of the portal house of {@code server}, at feet level. */
    Pos selectorPosition(String server) {
        int[] centre = HOUSES.get(server);
        if (centre == null) {
            throw new IllegalArgumentException("no portal house for " + server);
        }
        int dz = doorDirection(centre[1]);
        return new Pos(centre[0] + 0.5, FLOOR_Y, centre[1] + 3 * dz + 0.5);
    }

    /** Advances the weather by one check. Call it from a scheduler task, for example every few seconds. */
    public void tickWeather(RandomGenerator random) {
        if (instance.getWeather().isRaining()) {
            if (random.nextInt(RAIN_STOP_ONE_IN) == 0) {
                instance.setWeather(Weather.CLEAR);
            }
        } else if (random.nextInt(RAIN_START_ONE_IN) == 0) {
            instance.setWeather(Weather.RAIN);
        }
    }

    /** Layout of the lobby for {@code seed}: every non-air block by cell. */
    private static Map<Cell, Block> layout(long seed, String serverName) {
        Map<Cell, Block> blocks = new HashMap<>();
        RandomGenerator random = new Random(seed);
        buildPlaza(blocks);
        buildFountain(blocks);
        for (Map.Entry<String, int[]> house : HOUSES.entrySet()) {
            Block wood = pick(random, Block.OAK_PLANKS, Block.SPRUCE_PLANKS, Block.DARK_OAK_PLANKS);
            Block roof = pick(random, Block.OAK_PLANKS, Block.SPRUCE_PLANKS, Block.DARK_OAK_PLANKS);
            int[] centre = house.getValue();
            buildHouse(blocks, centre[0], centre[1], wood, roof);
            int dz = doorDirection(centre[1]);
            set(blocks, centre[0] + 2, FLOOR_Y, centre[1] + 4 * dz, sign("", house.getKey(), "Klick: Beitritt", ""));
        }
        buildTrees(blocks);
        buildLanternsAndBenches(blocks);
        set(blocks, SIGN_SERVER_NAME, sign(serverName, "Minecraft-Netzwerk", "", "Willkommen!"));
        set(blocks, SIGN_RULES, sign("Regeln", "1. Respekt zeigen", "2. Kein Griefing", "3. Kein Hacking"));
        set(blocks, SIGN_WEBSITE, sign("Discord", "Discord: /discord", "", ""));
        buildBarrier(blocks);
        return blocks;
    }

    private static void buildPlaza(Map<Cell, Block> blocks) {
        for (int x = PLAZA_MIN; x <= PLAZA_MAX; x++) {
            for (int z = PLAZA_MIN; z <= PLAZA_MAX; z++) {
                int edge = Math.min(Math.min(x - PLAZA_MIN, PLAZA_MAX - x), Math.min(z - PLAZA_MIN, PLAZA_MAX - z));
                Block surface;
                if (edge < 2) {
                    surface = Block.STONE_BRICKS;
                } else if (x == 0 || x == -1 || z == 0 || z == -1) {
                    surface = Block.POLISHED_ANDESITE;
                } else {
                    surface = Block.GRASS_BLOCK;
                }
                set(blocks, x, GROUND_Y, z, surface);
                for (int y = GROUND_Y - 3; y < GROUND_Y; y++) {
                    set(blocks, x, y, z, Block.STONE);
                }
            }
        }
    }

    private static void buildFountain(Map<Cell, Block> blocks) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                set(blocks, x, GROUND_Y, z, Block.STONE_BRICKS);
            }
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 0 || z != 0) {
                    set(blocks, x, GROUND_Y, z, Block.WATER);
                }
            }
        }
        set(blocks, 0, FLOOR_Y, 0, Block.POLISHED_ANDESITE);
        set(blocks, 0, FLOOR_Y + 1, 0, Block.POLISHED_ANDESITE);
        set(blocks, 0, FLOOR_Y + 2, 0, Block.LANTERN);
    }

    private static void buildHouse(Map<Cell, Block> blocks, int cx, int cz, Block wood, Block roof) {
        int dz = doorDirection(cz);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dzOff = -3; dzOff <= 3; dzOff++) {
                int x = cx + dx;
                int z = cz + dzOff;
                set(blocks, x, FLOOR_Y + 4, z, roof);
                if (Math.abs(dx) <= 2 && Math.abs(dzOff) <= 2) {
                    set(blocks, x, FLOOR_Y + 5, z, roof);
                }
                boolean wallCell = Math.abs(dx) == 3 || Math.abs(dzOff) == 3;
                if (!wallCell) {
                    continue;
                }
                boolean corner = Math.abs(dx) == 3 && Math.abs(dzOff) == 3;
                for (int y = FLOOR_Y; y < FLOOR_Y + 4; y++) {
                    set(blocks, x, y, z, corner ? Block.STONE_BRICKS : wood);
                }
            }
        }
        for (int y = FLOOR_Y; y <= FLOOR_Y + 1; y++) {
            set(blocks, cx, y, cz + 3 * dz, null);
        }
        set(blocks, cx - 3, FLOOR_Y + 1, cz, Block.GLASS_PANE);
        set(blocks, cx + 3, FLOOR_Y + 1, cz, Block.GLASS_PANE);
        set(blocks, cx, FLOOR_Y + 1, cz - 3 * dz, Block.GLASS_PANE);
    }

    private static void buildTrees(Map<Cell, Block> blocks) {
        int[][] trees = {{-26, -26}, {26, -26}, {-26, 26}, {26, 26}};
        for (int[] tree : trees) {
            int x = tree[0];
            int z = tree[1];
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                    if (!corner) {
                        set(blocks, x + dx, FLOOR_Y + 2, z + dz, Block.OAK_LEAVES);
                        set(blocks, x + dx, FLOOR_Y + 3, z + dz, Block.OAK_LEAVES);
                    }
                }
            }
            for (int y = FLOOR_Y; y < FLOOR_Y + 3; y++) {
                set(blocks, x, y, z, Block.OAK_LOG);
            }
        }
    }

    private static void buildLanternsAndBenches(Map<Cell, Block> blocks) {
        for (int s : new int[] {-1, 1}) {
            for (int t : new int[] {-1, 1}) {
                set(blocks, 2 * s, FLOOR_Y, 12 * t, Block.LANTERN);
                set(blocks, 12 * s, FLOOR_Y, 2 * t, Block.LANTERN);
            }
        }
        set(blocks, -6, FLOOR_Y, 6, Block.OAK_STAIRS.withProperty("facing", "east"));
        set(blocks, 6, FLOOR_Y, -6, Block.OAK_STAIRS.withProperty("facing", "west"));
    }

    private static void buildBarrier(Map<Cell, Block> blocks) {
        for (int y = GROUND_Y - 3; y <= BARRIER_TOP; y++) {
            for (int i = BARRIER_MIN; i <= BARRIER_MAX; i++) {
                set(blocks, BARRIER_MIN, y, i, Block.BARRIER);
                set(blocks, BARRIER_MAX, y, i, Block.BARRIER);
                set(blocks, i, y, BARRIER_MIN, Block.BARRIER);
                set(blocks, i, y, BARRIER_MAX, Block.BARRIER);
            }
        }
    }

    private static List<Pos> walkableWaypoints(Map<Cell, Block> blocks) {
        List<Cell> candidates = new ArrayList<>();
        for (int t = -28; t <= 28; t += 4) {
            candidates.add(new Cell(0, FLOOR_Y, t));
            candidates.add(new Cell(t, FLOOR_Y, 0));
        }
        for (int[] centre : HOUSES.values()) {
            int dz = doorDirection(centre[1]);
            candidates.add(new Cell(centre[0], FLOOR_Y, centre[1] + 4 * dz));
            candidates.add(new Cell(centre[0], FLOOR_Y, centre[1] + 5 * dz));
        }
        candidates.add(new Cell(-6, FLOOR_Y, 5));
        candidates.add(new Cell(-6, FLOOR_Y, 7));
        candidates.add(new Cell(6, FLOOR_Y, -5));
        candidates.add(new Cell(6, FLOOR_Y, -7));
        for (int s : new int[] {-4, 4}) {
            for (int t : new int[] {-4, 4}) {
                candidates.add(new Cell(s, FLOOR_Y, t));
            }
        }
        List<Pos> result = new ArrayList<>();
        for (Cell cell : candidates) {
            if (isWalkable(blocks, cell)) {
                Pos pos = new Pos(cell.x() + 0.5, cell.y(), cell.z() + 0.5);
                if (!result.contains(pos)) {
                    result.add(pos);
                }
            }
        }
        return List.copyOf(result);
    }

    private static boolean isWalkable(Map<Cell, Block> blocks, Cell feet) {
        Block below = blocks.get(new Cell(feet.x(), feet.y() - 1, feet.z()));
        return below != null && below.solid()
                && !blocks.containsKey(feet) && !blocks.containsKey(new Cell(feet.x(), feet.y() + 1, feet.z()));
    }

    /** Door side of a house: towards the plaza centre (z = 0). */
    private static int doorDirection(int centreZ) {
        return centreZ < 0 ? 1 : -1;
    }

    private static void paint(GenerationUnit unit, Map<Cell, Block> layout) {
        BlockVec start = unit.absoluteStart();
        BlockVec size = unit.size();
        for (Map.Entry<Cell, Block> entry : layout.entrySet()) {
            Cell cell = entry.getKey();
            if (cell.x() >= start.blockX() && cell.x() < start.blockX() + size.blockX()
                    && cell.y() >= start.blockY() && cell.y() < start.blockY() + size.blockY()
                    && cell.z() >= start.blockZ() && cell.z() < start.blockZ() + size.blockZ()) {
                unit.modifier().setBlock(cell.x(), cell.y(), cell.z(), entry.getValue());
            }
        }
    }

    private static Block pick(RandomGenerator random, Block... options) {
        return options[random.nextInt(options.length)];
    }

    private static void set(Map<Cell, Block> blocks, Pos pos, Block block) {
        set(blocks, pos.blockX(), pos.blockY(), pos.blockZ(), block);
    }

    /** Sets a cell; {@code null} or air removes it. */
    private static void set(Map<Cell, Block> blocks, int x, int y, int z, Block block) {
        Cell cell = new Cell(x, y, z);
        if (block == null || block.air()) {
            blocks.remove(cell);
        } else {
            blocks.put(cell, Objects.requireNonNull(block));
        }
    }

    /** A sign with four lines of front text, as Minecraft stores it in the block entity data. */
    private static Block sign(String... lines) {
        List<BinaryTag> messages = new ArrayList<>();
        for (String line : lines) {
            messages.add(StringBinaryTag.stringBinaryTag(jsonText(line)));
        }
        CompoundBinaryTag frontText = CompoundBinaryTag.builder()
                .put("messages", ListBinaryTag.from(messages))
                .putString("color", "black")
                .putByte("has_glowing_text", (byte) 0)
                .build();
        return Block.OAK_SIGN.withNbt(CompoundBinaryTag.builder().put("front_text", frontText).build());
    }

    private static String jsonText(String line) {
        return "{\"text\":\"" + line.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
    }

    private record Cell(int x, int y, int z) {
    }
}
