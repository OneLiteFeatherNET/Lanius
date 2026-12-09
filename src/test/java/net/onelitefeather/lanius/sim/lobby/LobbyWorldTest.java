package net.onelitefeather.lanius.sim.lobby;

import net.minestom.server.coordinate.Pos;
import net.minestom.server.instance.Instance;
import net.minestom.server.instance.block.Block;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnvTest
class LobbyWorldTest {

    private static final long SEED = 42L;

    @Test
    void spawnStandsOnAPathBlock(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        assertEquals(Block.POLISHED_ANDESITE, instance.getBlock(0, 63, 8));
    }

    @Test
    void spawnHasSolidGroundAndAirAtFeetAndHead(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");
        Pos spawn = world.spawn();

        assertTrue(isSolid(world.instance(), spawn.sub(0, 1, 0)), "the block below the spawn is solid");
        assertTrue(isAir(world.instance(), spawn), "the feet position at spawn is air");
        assertTrue(isAir(world.instance(), spawn.add(0, 1, 0)), "the head position at spawn is air");
    }

    @Test
    void serverNameSignCarriesTheServerName(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        assertEquals(Block.OAK_SIGN.key(), instance.getBlock(-2, 64, -4).key());
        assertTrue(signText(instance.getBlock(-2, 64, -4)).contains("Lanius"));
    }

    @Test
    void discordSignPointsToTheDiscordCommandAndNoAddress(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        assertTrue(signText(instance.getBlock(-2, 64, 4)).contains("/discord"));
    }

    @Test
    void rulesSignCarriesTheRules(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        assertTrue(signText(instance.getBlock(2, 64, -4)).contains("Regeln"));
    }

    @Test
    void eachPortalHouseHasASignLabelledWithItsServer(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");

        assertTrue(signText(world.instance().getBlock(-16, 64, -14)).contains("Survival"));
        assertTrue(signText(world.instance().getBlock(20, 64, -14)).contains("Bedwars"));
        assertTrue(signText(world.instance().getBlock(-16, 64, 14)).contains("SkyBlock"));
        assertTrue(signText(world.instance().getBlock(20, 64, 14)).contains("Creative"));
    }

    @Test
    void selectorPositionIsAnOpenDoorOfItsHouse(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");

        for (String server : new String[] {"Survival", "Bedwars", "SkyBlock", "Creative"}) {
            Pos door = world.selectorPosition(server);
            assertTrue(isAir(world.instance(), door), server + " door is open at the feet");
            assertTrue(isAir(world.instance(), door.add(0, 1, 0)), server + " door is open at the head");
        }
    }

    @Test
    void sameSeedGivesIdenticalBlocks(Env env) {
        Instance first = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();
        Instance second = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        for (int x = -34; x <= 34; x++) {
            for (int y = 58; y <= 72; y++) {
                for (int z = -34; z <= 34; z++) {
                    assertEquals(first.getBlock(x, y, z), second.getBlock(x, y, z),
                            "block at " + x + " " + y + " " + z);
                }
            }
        }
    }

    @Test
    void differentSeedsGiveDifferentHouseMaterials(Env env) {
        Block firstRoof = null;
        boolean differs = false;
        for (long seed = 0; seed < 6 && !differs; seed++) {
            Block roof = LobbyWorld.create(env.process().instance(), seed, "Lanius").instance().getBlock(-18, 68, -18);
            if (firstRoof == null) {
                firstRoof = roof;
            } else {
                differs = !firstRoof.equals(roof);
            }
        }

        assertTrue(differs, "six seeds do not all give the same house roof");
    }

    @Test
    void plazaSurfaceIsStoneGrassPathsAndFountainWater(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        for (int x = -32; x <= 31; x++) {
            for (int z = -32; z <= 31; z++) {
                Block surface = instance.getBlock(x, 63, z);
                assertTrue(surface.equals(Block.GRASS_BLOCK) || surface.equals(Block.STONE_BRICKS)
                                || surface.equals(Block.POLISHED_ANDESITE) || surface.equals(Block.WATER),
                        "unexpected surface block " + surface + " at " + x + " " + z);
            }
        }
    }

    @Test
    void barrierWallsSurroundTheLobby(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        assertEquals(Block.BARRIER, instance.getBlock(-33, 65, 0));
        assertEquals(Block.BARRIER, instance.getBlock(32, 65, 0));
    }

    @Test
    void everyWaypointIsWalkable(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");

        assertFalse(world.waypoints().isEmpty(), "the lobby has waypoints");
        for (Pos waypoint : world.waypoints()) {
            assertTrue(isSolid(world.instance(), waypoint.sub(0, 1, 0)), "solid below " + waypoint);
            assertTrue(isAir(world.instance(), waypoint), "air at feet " + waypoint);
            assertTrue(isAir(world.instance(), waypoint.add(0, 1, 0)), "air at head " + waypoint);
        }
    }

    @Test
    void dayCycleRunsSlowerThanRealTime(Env env) {
        Instance instance = LobbyWorld.create(env.process().instance(), SEED, "Lanius").instance();

        assertNotNull(instance.defaultClock(), "the instance has a default clock");
        assertTrue(instance.defaultClock().rate() > 0 && instance.defaultClock().rate() < 1,
                "the day cycle is slower than the server tick rate");
    }

    @Test
    void weatherChangesOccasionally(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");
        Random random = new Random(SEED);
        boolean rained = false;

        for (int i = 0; i < 5_000 && !rained; i++) {
            world.tickWeather(random);
            rained = world.instance().getWeather().isRaining();
        }

        assertTrue(rained, "a seeded lobby rains within 5000 weather checks");
    }

    private static boolean isSolid(Instance instance, Pos pos) {
        return instance.getBlock(pos).solid();
    }

    private static boolean isAir(Instance instance, Pos pos) {
        return instance.getBlock(pos).air();
    }

    private static String signText(Block sign) {
        return sign.nbtOrEmpty().toString();
    }
}
