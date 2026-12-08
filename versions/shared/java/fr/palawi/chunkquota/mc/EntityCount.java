package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.count.DimensionCounts;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The rules an entity counts for and the chunk it counts in, so that its removal or move takes
 * back exactly what its add gave, whatever happened to it since (named, tamed, leashed).
 *
 * @param state the server state that counted it; a reloaded config starts a new one
 */
public record EntityCount(
        QuotaServer state, DimensionCounts<BlockState, EntityType<?>> dimension, int[] rules, long chunk) {
    EntityCount inChunk(long newChunk) {
        return new EntityCount(state, dimension, rules, newChunk);
    }
}
