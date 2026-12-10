package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.count.EntityAddSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Refuses a new mob (DENY-01) that would put its chunk over an entity rule's limit. Only new mobs:
 * entities loaded from disk, placed by world generation, arriving through a teleport, made by a
 * command or spared ({@link fr.palawi.chunkquota.core.count.EntityAddSource#SPARED}) are let
 * through, and so are the passengers of a vehicle let through, the ender dragon, the wither and
 * every entity that is not a mob. Server thread only.
 */
public final class Refusals {
    private static final int[] NONE = new int[0];

    private Refusals() {}

    /** Whether the game must not add this entity; called before the add. */
    public static boolean refuseEntity(Entity entity, boolean loadedFromDisk) {
        QuotaServer state = QuotaServer.onServerThread();
        if (state == null
                || !state.config().denyEntities()
                || !(entity.level() instanceof ServerLevel level)
                || EntityAdds.TRACKER.sourceOf(loadedFromDisk) != EntityAddSource.NEW) {
            return false;
        }
        if (!(entity instanceof Mob) || EntityDrops.neverRemoved(entity)) {
            return false;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        int[] rules = dimension.entityRules(entity.getType());
        if (rules.length == 0 || ChunkScan.exemption(entity).exempt() || ridesAnAddedVehicle(entity, level)) {
            return false;
        }
        long chunk = ChunkScan.chunkOf(entity.blockPosition());
        int rule = dimension.overWithOneMore(chunk, rules, NONE);
        if (rule < 0) {
            return false;
        }
        state.actions()
                .refused(dimension.id(), chunk, state.config().rules().get(rule).name(), state.now());
        SpawnEggRefund.refused();
        // Marked removed for the game code that keeps the mob (a raid's wave): its riders get off,
        // so a chicken jockey's zombie is added on its own rather than on a chicken not in the level.
        entity.discard();
        return true;
    }

    /** A passenger whose vehicle was let through: refusing it would split them. */
    private static boolean ridesAnAddedVehicle(Entity entity, ServerLevel level) {
        Entity vehicle = entity.getVehicle();
        return vehicle != null && level.getEntity(vehicle.getUUID()) == vehicle;
    }
}
