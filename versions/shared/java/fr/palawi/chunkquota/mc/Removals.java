package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.ModInfo;
import fr.palawi.chunkquota.core.action.ActionBudget;
import fr.palawi.chunkquota.core.action.ExcessPass;
import fr.palawi.chunkquota.core.action.RemovalOrder;
import fr.palawi.chunkquota.core.alert.ActionMessages;
import fr.palawi.chunkquota.core.config.Config;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.rules.RuleKind;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Removes the excess of the open incidents (REM-01 to REM-04): a pass every
 * {@code actions.removeEntities.seconds} over every incident, oldest first, and an entity pass on
 * the first tick where a chunk whose entities loaded from disk is loaded with them. Runs from the
 * server tick, so never during a chunk load or save, and only in loaded chunks. Server thread only.
 */
public final class Removals {
    private static final Logger LOGGER = LoggerFactory.getLogger(ModInfo.MOD_ID);
    private static final int TICKS_PER_SECOND = 20;

    private final boolean entities;
    private final boolean blocks;
    private final int passTicks;
    private final ActionBudget budget;
    private final Reference2ObjectOpenHashMap<ServerLevel, LongSet> entitiesLoaded =
            new Reference2ObjectOpenHashMap<>();
    /**
     * The targets each open incident failed to remove (a block and its position, an entity's UUID):
     * passed over until the incident closes, so they do not take the budget again on every pass.
     */
    private final Map<Integer, Set<Object>> failed;

    private long lastPass;

    /**
     * @param previous the removals before a config reload, whose actions of the last minute, failed
     *     targets and chunks waiting for their entities carry over
     */
    Removals(Config config, Removals previous) {
        entities = config.removeEntities();
        blocks = config.removeBlocks();
        passTicks = config.removeEntitiesSeconds() * TICKS_PER_SECOND;
        if (previous == null) {
            budget = new ActionBudget(
                    config.removeEntitiesMaxPerPass(), config.removeBlocksMaxPerPass(), config.actionsMaxPerMinute());
            failed = new HashMap<>();
        } else {
            failed = previous.failed;
            budget = previous.budget.reloaded(
                    config.removeEntitiesMaxPerPass(), config.removeBlocksMaxPerPass(), config.actionsMaxPerMinute());
            lastPass = previous.lastPass;
            if (entities) {
                entitiesLoaded.putAll(previous.entitiesLoaded);
            }
        }
    }

    /** An entity was loaded from disk: its chunk gets an entity pass once it is loaded. */
    public static void entityLoaded(Entity entity) {
        QuotaServer state = QuotaServer.onServerThread();
        if (state != null && entity.level() instanceof ServerLevel level) {
            state.actions().removals().loaded(level, ChunkScan.chunkOf(entity.blockPosition()));
        }
    }

    private void loaded(ServerLevel level, long chunk) {
        if (entities) {
            entitiesLoaded.computeIfAbsent(level, key -> new LongOpenHashSet()).add(chunk);
        }
    }

    void tick(QuotaServer state) {
        long now = state.now();
        boolean periodic = (entities || blocks) && now - lastPass >= passTicks;
        boolean waiting = waitingChunks();
        if (waiting || periodic) {
            budget.startPass();
        }
        if (waiting) {
            for (Incident incident : oldestFirst(state)) {
                ServerLevel level = state.level(incident.dimension());
                LongSet chunks = level == null ? null : entitiesLoaded.get(level);
                if (chunks != null
                        && chunks.contains(incident.chunk())
                        && ready(state, level, incident.chunk())
                        && kind(state, incident) == RuleKind.ENTITIES) {
                    removeEntities(state, incident);
                }
            }
            forgetDone(state);
        }
        if (periodic) {
            lastPass = now;
            List<Incident> open = oldestFirst(state);
            Set<Integer> openIds = new HashSet<>();
            open.forEach(incident -> openIds.add(incident.id()));
            failed.keySet().retainAll(openIds);
            for (Incident incident : open) {
                RuleKind kind = kind(state, incident);
                if (kind == RuleKind.ENTITIES && entities) {
                    removeEntities(state, incident);
                } else if (kind == RuleKind.BLOCKS && blocks) {
                    removeBlocks(state, incident);
                }
            }
        }
    }

    private boolean waitingChunks() {
        for (LongSet chunks : entitiesLoaded.values()) {
            if (!chunks.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * A chunk's entities may load before the chunk itself: it waits until both are loaded, and is
     * dropped once done or once its entities unload.
     */
    private static boolean ready(QuotaServer state, ServerLevel level, long chunk) {
        return state.dimension(level).loaded(chunk) && level.areEntitiesLoaded(chunk);
    }

    private void forgetDone(QuotaServer state) {
        for (var entry : entitiesLoaded.reference2ObjectEntrySet()) {
            ServerLevel level = entry.getKey();
            LongIterator chunks = entry.getValue().iterator();
            while (chunks.hasNext()) {
                long chunk = chunks.nextLong();
                if (ready(state, level, chunk) || !level.areEntitiesLoaded(chunk)) {
                    chunks.remove();
                }
            }
        }
    }

    private static List<Incident> oldestFirst(QuotaServer state) {
        List<Incident> incidents = state.counter().incidents().newestFirst();
        Collections.reverse(incidents);
        incidents.removeIf(incident -> !incident.open());
        return incidents;
    }

    private static RuleKind kind(QuotaServer state, Incident incident) {
        return state.config().rules().get(incident.rule()).kind();
    }

    private void removeEntities(QuotaServer state, Incident incident) {
        ServerLevel level = state.level(incident.dimension());
        long chunk = incident.chunk();
        if (level == null || !overInLoadedChunk(state, level, incident) || !level.areEntitiesLoaded(chunk)) {
            return;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        int rule = incident.rule();
        Set<Object> failedHere = failed.computeIfAbsent(incident.id(), id -> new HashSet<>());
        List<Entity> counted = ChunkScan.entities(state, level, chunk, rule);
        boolean neverRemovedSeen = counted.stream().anyMatch(EntityDrops::neverRemoved);
        ExcessPass.Result result = ExcessPass.run(
                RemovalOrder.entities(counted, Entity::getUUID),
                incident.limit(),
                () -> dimension.count(chunk, rule),
                () -> budget.takeEntities(state.now(), 1) == 1,
                entity -> !failedHere.contains(entity.getUUID()) && removable(state, entity, chunk, rule),
                entity -> {
                    BlockPos pos = entity.blockPosition();
                    boolean done = act(
                            incident,
                            false,
                            EntityType.getKey(entity.getType()).toString(),
                            new Position(pos.getX(), pos.getY(), pos.getZ()),
                            () -> {
                                EntityDrops.remove(entity, level);
                                return entity.isRemoved();
                            },
                            entity::isRemoved);
                    if (!done) {
                        failedHere.add(entity.getUUID());
                    }
                    return done;
                });
        report(state, incident, dimension, false, result, neverRemovedSeen);
    }

    /**
     * An entity named, tamed or leashed since its chunk was counted still counts until the next
     * recount: it leaves the count here, so the pass does not remove another one in its place.
     */
    private static boolean removable(QuotaServer state, Entity entity, long chunk, int rule) {
        if (entity.isRemoved() || !ChunkScan.counts(state, entity, chunk, rule) || EntityDrops.neverRemoved(entity)) {
            return false;
        }
        if (ChunkScan.exemption(entity).exempt()) {
            QuotaServer.exempted(entity);
            return false;
        }
        return true;
    }

    private void removeBlocks(QuotaServer state, Incident incident) {
        ServerLevel level = state.level(incident.dimension());
        if (level == null || !overInLoadedChunk(state, level, incident)) {
            return;
        }
        long chunk = incident.chunk();
        LevelChunk loaded = level.getChunkSource().getChunkNow(ChunkKeys.x(chunk), ChunkKeys.z(chunk));
        if (loaded == null) {
            return;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        int rule = incident.rule();
        if (!budget.hasBlocks(state.now())) {
            LOGGER.info(ActionMessages.cappedLog(incident, dimension.count(chunk, rule) - incident.limit()));
            return;
        }
        Set<Object> failedHere = failed.computeIfAbsent(incident.id(), id -> new HashSet<>());
        ExcessPass.Result result = ExcessPass.run(
                RemovalOrder.blocks(ChunkScan.blocks(dimension, loaded, rule)),
                incident.limit(),
                () -> dimension.count(chunk, rule),
                () -> budget.takeBlocks(state.now(), 1) == 1,
                position -> {
                    BlockState block = level.getBlockState(blockPos(position));
                    return !failedHere.contains(new FailedBlock(position, block.getBlock()))
                            && ChunkScan.contains(dimension.blockRules(block), rule);
                },
                position -> {
                    BlockPos pos = blockPos(position);
                    BlockState block = level.getBlockState(pos);
                    int before = dimension.count(chunk, rule);
                    boolean done = act(
                            incident,
                            true,
                            BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString(),
                            position,
                            () -> breakBlock(level, loaded, pos, block, () -> dimension.count(chunk, rule) == before),
                            () -> level.getBlockState(pos) != block);
                    if (!done) {
                        failedHere.add(new FailedBlock(position, block.getBlock()));
                    }
                    return done;
                });
        report(state, incident, dimension, true, result, false);
    }

    private static boolean overInLoadedChunk(QuotaServer state, ServerLevel level, Incident incident) {
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        return !dimension.ignored()
                && dimension.loaded(incident.chunk())
                && dimension.count(incident.chunk(), incident.rule()) > incident.limit();
    }

    /**
     * Runs one removal and logs it once done. A removal that leaves its target, or throws (a modded
     * block whose loot fails), is logged as failed and the pass goes on: thrown from the server
     * tick, the exception would stop the server, and the next pass after a restart would hit the
     * same target. One that throws once its target is gone (while dropping its loot) is logged as
     * done, with the exception and a warning that part of the loot may be lost. A linkage error (a
     * modded loot that needs a missing optional mod) is caught as well, for the same reason.
     *
     * @param gone whether the target has left the level, read after an exception
     */
    private static boolean act(
            Incident incident,
            boolean isBlock,
            String target,
            Position position,
            BooleanSupplier removal,
            BooleanSupplier gone) {
        boolean done;
        try {
            done = removal.getAsBoolean();
        } catch (RuntimeException | LinkageError e) {
            done = gone.getAsBoolean();
            LOGGER.error(
                    done
                            ? ActionMessages.removedWithErrorLog(incident, isBlock, target, position)
                            : ActionMessages.failedLog(incident, isBlock, target, position),
                    e);
            return done;
        }
        if (done) {
            LOGGER.info(ActionMessages.removedLog(incident, isBlock, target, position));
        } else {
            LOGGER.warn(ActionMessages.failedLog(incident, isBlock, target, position));
        }
        return done;
    }

    /**
     * Breaks a block with its loot, or its own item when the loot gives nothing (the top half of a
     * door, glass); its container drops its contents as it is removed. Drops follow
     * {@code doTileDrops}, as {@link Block#popResource} checks it. A block the level does not change
     * (a fluid source) drops nothing. A block that throws once it is gone (a modded container whose
     * removal fails) still drops its loot.
     *
     * @param countUnchanged whether the count still has the block, read after an exception: the
     *     exception then left {@code LevelChunk.setBlockState} after the change and before the count
     *     hook
     */
    private static boolean breakBlock(
            ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState block, BooleanSupplier countUnchanged) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        List<ItemStack> loot = Block.getDrops(block, level, pos, blockEntity);
        Item item = block.getBlock().asItem();
        List<ItemStack> drops = !loot.isEmpty() || item == Items.AIR ? loot : List.of(new ItemStack(item));
        boolean destroyed;
        try {
            destroyed = level.destroyBlock(pos, false);
        } catch (RuntimeException | LinkageError e) {
            BlockState now = level.getBlockState(pos);
            if (now != block) {
                if (countUnchanged.getAsBoolean()) {
                    attempt(e, () -> finishChange(level, chunk, pos, block, now));
                }
                attempt(e, () -> popAll(level, pos, drops));
            }
            throw e;
        }
        if (destroyed) {
            popAll(level, pos, drops);
        }
        return destroyed;
    }

    /** Runs a step after a failure, adding its own failure to the first one. */
    private static void attempt(Throwable first, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | LinkageError next) {
            first.addSuppressed(next);
        }
    }

    private static void popAll(ServerLevel level, BlockPos pos, List<ItemStack> drops) {
        for (ItemStack drop : drops) {
            Block.popResource(level, pos, drop);
        }
    }

    /**
     * Does what {@code LevelChunk.setBlockState} and {@code Level.setBlock} skipped when the old
     * block threw in {@code onRemove}, after the chunk took the new state: without it the old block
     * entity stays, the chunk may not be saved (the block would come back with its loot already
     * dropped), clients keep the old block and neighbours are not told.
     */
    private static void finishChange(
            ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState old, BlockState now) {
        if (!now.is(old.getBlock())) {
            level.removeBlockEntity(pos);
        }
        now.onPlace(level, pos, old, false);
        chunk.setUnsaved(true);
        QuotaServer.blockChanged(chunk, pos, old, now);
        level.sendBlockUpdated(pos, old, now, Block.UPDATE_ALL);
        level.blockUpdated(pos, old.getBlock());
        old.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
        now.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
        now.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
        level.onBlockStateChange(pos, old, now);
    }

    /** A block a pass failed to break, passed over while the same block stays at its position. */
    private record FailedBlock(Position position, Block block) {}

    private void report(
            QuotaServer state,
            Incident incident,
            DimensionCounts<BlockState, EntityType<?>> dimension,
            boolean isBlocks,
            ExcessPass.Result result,
            boolean neverRemovedSeen) {
        if (result.capped()) {
            LOGGER.info(ActionMessages.cappedLog(incident, result.left()));
        } else if (result.left() > 0 && neverRemovedSeen) {
            LOGGER.info(ActionMessages.neverRemovedLog(incident, result.left()));
        }
        if (result.removed() > 0) {
            incident.addAction(ActionMessages.action(isBlocks, result.removed()));
            state.alerts()
                    .acted(
                            incident,
                            ActionMessages.removed(
                                    incident,
                                    isBlocks,
                                    result.removed(),
                                    dimension.count(incident.chunk(), incident.rule()),
                                    state.overInChunk(incident)),
                            state.now());
        }
    }

    private static BlockPos blockPos(Position position) {
        return new BlockPos(position.x(), position.y(), position.z());
    }
}
