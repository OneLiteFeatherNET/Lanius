package net.onelitefeather.lanius.sim.lobby;

import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.metadata.avatar.PlayerMeta;
import net.minestom.server.instance.Instance;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnvTest
class LobbyNpcTest {

    private static final long TICK_MILLIS = 50L;
    private static final int TICKS = 200;

    @Test
    void npcMovesAfterTenSecondsOfTicks(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), 42L, "Lanius");
        Instance instance = world.instance();
        LobbyNpc npc = new LobbyNpc(new UUID(0L, 1L), "Example_12", 3);
        npc.attach(new NpcWalker(world.waypoints(), new Random(42L)));
        npc.setInstance(instance, world.waypoints().get(0)).join();
        Pos start = npc.getPosition();

        long now = 0;
        for (int i = 0; i < TICKS; i++) {
            env.tick();
            npc.step(now, null);
            now += TICK_MILLIS;
        }

        assertTrue(npc.getPosition().distance(start) > 0.0,
                "after " + TICKS + " ticks the NPC has left its start position");
    }

    @Test
    void npcKeepsItsDisplayNameAndSkinIndex(Env env) {
        LobbyNpc npc = new LobbyNpc(new UUID(0L, 2L), "Example_13", 5);

        assertEquals("Example_13", npc.displayName());
        assertEquals(5, npc.skinIndex());
        assertTrue(npc.getEntityMeta() instanceof PlayerMeta, "the NPC uses player metadata");
    }
}
