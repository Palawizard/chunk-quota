package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.count.PaletteCounts;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.rules.Exemption;
import fr.palawi.chunkquota.mixin.PersistentEntitySectionManagerAccessor;
import fr.palawi.chunkquota.mixin.ServerLevelAccessor;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.entity.EntitySectionStorage;

/** Reads the blocks and entities of a loaded chunk: palette counts, entity sections, positions. */
final class ChunkScan {
    private ChunkScan() {}

    /**
     * One count per rule from the game's palette count of each section that can hold a target
     * (CNT-01); a section whose palette has no matching state is skipped.
     */
    static int[] blockCounts(DimensionCounts<BlockState, EntityType<?>> dimension, LevelChunk chunk) {
        PaletteCounts<BlockState> counts = dimension.paletteCounts();
        for (LevelChunkSection section : chunk.getSections()) {
            if (section.maybeHas(state -> dimension.blockRules(state).length > 0)) {
                section.getStates().count(counts::accept);
            }
        }
        return counts.counts();
    }

    /** The first block of the chunk that counts for the rule, lowest section first (CNT-04). */
    static Position firstBlock(DimensionCounts<BlockState, EntityType<?>> dimension, LevelChunk chunk, int rule) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (!section.maybeHas(state -> contains(dimension.blockRules(state), rule))) {
                continue;
            }
            int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (contains(dimension.blockRules(section.getBlockState(x, y, z)), rule)) {
                            return new Position(
                                    chunk.getPos().getMinBlockX() + x,
                                    baseY + y,
                                    chunk.getPos().getMinBlockZ() + z);
                        }
                    }
                }
            }
        }
        return null;
    }

    /** Every entity whose entity section lies in the chunk, as the entity counts place them. */
    static void forEachEntity(ServerLevel level, long chunk, Consumer<Entity> action) {
        sectionStorage(level)
                .getExistingSectionsInChunk(chunk)
                .forEach(section -> section.getEntities().forEach(action));
    }

    /** The chunks that hold entities, loaded or waiting for their chunk; a copy. */
    static LongSet entityChunks(ServerLevel level) {
        return sectionStorage(level).getAllChunksWithExistingSections();
    }

    private static EntitySectionStorage<Entity> sectionStorage(ServerLevel level) {
        return ((PersistentEntitySectionManagerAccessor) ((ServerLevelAccessor) level).chunkquota$entityManager())
                .chunkquota$sectionStorage();
    }

    /** Why the entity is never counted (RULE-02), or {@link Exemption#NONE}. */
    static Exemption exemption(Entity entity) {
        return Exemption.of(
                entity instanceof Player
                        || entity instanceof ItemEntity
                        || entity instanceof ExperienceOrb
                        || entity instanceof Projectile,
                entity.hasCustomName(),
                entity instanceof OwnableEntity owned && owned.getOwnerUUID() != null,
                Game.leashed(entity),
                entity.hasPassenger(passenger -> passenger instanceof Player));
    }

    static long chunkOf(BlockPos pos) {
        return ChunkKeys.pack(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    static boolean contains(int[] rules, int rule) {
        for (int candidate : rules) {
            if (candidate == rule) {
                return true;
            }
        }
        return false;
    }
}
