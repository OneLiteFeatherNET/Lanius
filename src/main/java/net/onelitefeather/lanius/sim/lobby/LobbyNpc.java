package net.onelitefeather.lanius.sim.lobby;

import net.kyori.adventure.text.Component;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.coordinate.Vec;
import net.minestom.server.entity.Entity;
import net.minestom.server.entity.EntityType;
import net.minestom.server.entity.metadata.avatar.PlayerMeta;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * A fake player rendered as a plain {@link EntityType#PLAYER} entity in the lobby. It has no connection, no session
 * and no event path, so it produces no telemetry.
 *
 * <p>The tab-list entry is not sent here. The integrator sends the {@code PlayerInfoUpdatePacket} for this NPC
 * (same UUID, same display name, skin chosen by the integrator) to each visitor <em>before</em> it calls
 * {@link #setInstance(net.minestom.server.instance.Instance, Pos)}, so the client knows the profile when the entity
 * appears.
 *
 * <p>The NPC moves only through {@link #step(long, Pos)}, which the integrator calls once per server tick with the
 * time from the injected clock. Each call asks the attached {@link NpcWalker} for a decision and applies it as a
 * straight-line move (teleport), a head and body turn, a jump or a sneak.
 */
public final class LobbyNpc extends Entity {

    /** Initial upward speed of a jump in blocks per second, equal to the player jump height of about 1.25 blocks. */
    private static final double JUMP_VELOCITY_BLOCKS_PER_SECOND = 8.4;
    private static final long TICK_MILLIS = 50L;

    private final String displayName;
    private final int skinIndex;
    private @Nullable NpcWalker walker;
    private long lastStepMillis = Long.MIN_VALUE;

    /**
     * @param uuid        the profile UUID, the same one the tab-list entry uses
     * @param displayName the name shown above the NPC, equal to its tab-list name
     * @param skinIndex   which of the built-in default skins the integrator assigned; also varies the hat layer
     */
    public LobbyNpc(UUID uuid, String displayName, int skinIndex) {
        super(EntityType.PLAYER, uuid);
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        this.skinIndex = skinIndex;
        setCustomName(Component.text(displayName));
        setCustomNameVisible(false);
        PlayerMeta meta = (PlayerMeta) getEntityMeta();
        meta.setJacketEnabled(true);
        meta.setHatEnabled(skinIndex % 2 == 0);
    }

    String displayName() {
        return displayName;
    }

    int skinIndex() {
        return skinIndex;
    }

    /** Sets the walker that decides this NPC's movement. Until it is set, {@link #step(long, Pos)} does nothing. */
    public void attach(NpcWalker walker) {
        this.walker = Objects.requireNonNull(walker, "walker");
    }

    /**
     * Applies one decision of the walker.
     *
     * @param nowMillis      the current time from the injected clock
     * @param nearestVisitor the closest visitor, or {@code null}
     */
    public void step(long nowMillis, @Nullable Pos nearestVisitor) {
        if (walker == null) {
            return;
        }
        long elapsed = lastStepMillis == Long.MIN_VALUE ? TICK_MILLIS : nowMillis - lastStepMillis;
        lastStepMillis = nowMillis;
        Pos current = getPosition();
        NpcWalker.Action action = walker.next(current, nearestVisitor, nowMillis);
        setSneaking(action instanceof NpcWalker.Sneak);
        if (action instanceof NpcWalker.Move move) {
            float yaw = NpcWalker.yawToward(current, move.target());
            setView(yaw, 0, yaw);
            teleport(NpcWalker.advance(current, move.target(), elapsed));
        } else if (action instanceof NpcWalker.Look look) {
            float yaw = NpcWalker.yawToward(current, look.at());
            setView(yaw, 0, yaw);
        } else if (action instanceof NpcWalker.Jump) {
            setVelocity(new Vec(0, JUMP_VELOCITY_BLOCKS_PER_SECOND, 0));
        }
    }
}
