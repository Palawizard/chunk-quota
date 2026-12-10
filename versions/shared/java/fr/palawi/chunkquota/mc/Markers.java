package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.action.RemovalOrder;
import fr.palawi.chunkquota.core.alert.AlertLine;
import fr.palawi.chunkquota.core.alert.MarkerLines;
import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.marker.MarkerSets;
import fr.palawi.chunkquota.core.rules.Rule;
import fr.palawi.chunkquota.core.rules.RuleKind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * The markers of {@code /chunkquota show} (CMD-04): display entities that live on one player's
 * client only. They are built outside any level's entity list and sent as packets, never added to a
 * level or saved, so a crash leaves nothing in the world. The server removes them at the end of the
 * set's lifetime, on {@code show off}, or when the player's next set replaces them. Lifetimes run on
 * the server's tick count, which goes on under {@code /tick freeze}.
 */
final class Markers {
    private static final int TICKS_PER_SECOND = 20;
    private static final int GLOW_COLOR = 0xFFAA00;
    private static final float BLOCK_SIZE = 1.01f;
    private static final float ENTITY_SIZE = 0.5f;
    private static final double LABEL_HEIGHT = 2.0;

    private final MarkerSets<UUID> sets = new MarkerSets<>();

    /** The answer to {@code show}, and whether it sent markers. */
    record Answer(AlertLine line, boolean shown) {}

    /** Sends the player the markers of the incident, replacing their previous set. */
    Answer show(QuotaServer state, ServerPlayer player, Incident incident) {
        ServerLevel level = player.serverLevel();
        if (!Game.dimensionId(level).equals(incident.dimension())) {
            return new Answer(MarkerLines.otherDimension(incident), false);
        }
        int rule = state.config().rules().indexOf(incident.ruleName());
        if (rule < 0) {
            return new Answer(MarkerLines.ruleGone(incident), false);
        }
        Rule current = state.config().rules().get(rule);
        DimensionCounts<BlockState, EntityType<?>> dimension = state.dimension(level);
        long chunk = incident.chunk();
        LevelChunk loaded = level.getChunkSource().getChunkNow(ChunkKeys.x(chunk), ChunkKeys.z(chunk));
        boolean entities = current.kind() == RuleKind.ENTITIES;
        if (dimension.ignored()
                || !dimension.loaded(chunk)
                || loaded == null
                || (entities && !level.areEntitiesLoaded(chunk))) {
            return new Answer(MarkerLines.chunkNotLoaded(incident), false);
        }
        List<Vec3> targets =
                entities ? entityTargets(state, level, chunk, rule) : blockTargets(dimension, loaded, rule);
        if (targets.isEmpty()) {
            return new Answer(MarkerLines.nothingCounted(incident), false);
        }
        int max = state.config().markersMaxPerShow();
        List<Vec3> shown = targets.subList(0, Math.min(max, targets.size()));
        int[] ids = new int[shown.size() + 1];
        for (int i = 0; i < shown.size(); i++) {
            Vec3 target = shown.get(i);
            ids[i] = entities
                    ? send(player, box(level, target, ENTITY_SIZE))
                    : send(player, box(level, target.add(0, (1 - BLOCK_SIZE) / 2, 0), BLOCK_SIZE));
        }
        Vec3 main = incident.position() == null ? shown.get(0) : bottomCentre(incident.position());
        String text = MarkerLines.label(incident, targets.size(), current.limit());
        ids[shown.size()] = send(player, label(level, main.add(0, LABEL_HEIGHT, 0), text));
        int seconds = state.config().markersLifetimeSeconds();
        remove(
                player,
                sets.replace(player.getUUID(), ids, player.server.getTickCount() + (long) seconds * TICKS_PER_SECOND));
        return new Answer(MarkerLines.shown(incident, shown.size(), targets.size(), seconds), true);
    }

    /** {@code show off}: removes the player's set from their client. */
    AlertLine hide(ServerPlayer player) {
        int[] ids = sets.remove(player.getUUID());
        remove(player, ids);
        return MarkerLines.removed(ids.length > 0);
    }

    /**
     * Removes the sets whose lifetime ended. A player who left has a new client with none of them;
     * one who changed dimension dropped them with the old level, and the ids are unknown to it.
     */
    void tick(MinecraftServer server) {
        if (sets.isEmpty()) {
            return;
        }
        sets.expire(server.getTickCount(), (uuid, ids) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                remove(player, ids);
            }
        });
    }

    /** The bottom centre of each counted block, in removal order (top first). */
    private static List<Vec3> blockTargets(
            DimensionCounts<BlockState, EntityType<?>> dimension, LevelChunk chunk, int rule) {
        List<Vec3> targets = new ArrayList<>();
        for (Position position : RemovalOrder.blocks(ChunkScan.blocks(dimension, chunk, rule))) {
            targets.add(bottomCentre(position));
        }
        return targets;
    }

    /** The position of each counted entity now, in removal order (by UUID). */
    private static List<Vec3> entityTargets(QuotaServer state, ServerLevel level, long chunk, int rule) {
        List<Vec3> targets = new ArrayList<>();
        for (Entity entity : RemovalOrder.entities(ChunkScan.entities(state, level, chunk, rule), Entity::getUUID)) {
            targets.add(entity.position());
        }
        return targets;
    }

    private static Vec3 bottomCentre(Position position) {
        return new Vec3(position.x() + 0.5, position.y(), position.z() + 0.5);
    }

    /** A glowing glass cube of {@code size}, its bottom centre at {@code at}. */
    private static Entity box(ServerLevel level, Vec3 at, float size) {
        Display.BlockDisplay display = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
        CompoundTag tag = displayTag();
        tag.put("block_state", NbtUtils.writeBlockState(Blocks.GLASS.defaultBlockState()));
        CompoundTag transformation = new CompoundTag();
        transformation.put("translation", floats(-size / 2, 0, -size / 2));
        transformation.put("left_rotation", floats(0, 0, 0, 1));
        transformation.put("scale", floats(size, size, size));
        transformation.put("right_rotation", floats(0, 0, 0, 1));
        tag.put("transformation", transformation);
        tag.putBoolean("Glowing", true);
        tag.putInt("glow_color_override", GLOW_COLOR);
        display.load(tag);
        display.setPos(at);
        return display;
    }

    /** A text that faces the viewer and shows through blocks (glowing does not apply to text). */
    private static Entity label(ServerLevel level, Vec3 at, String text) {
        Display.TextDisplay display = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
        CompoundTag tag = displayTag();
        tag.putString("text", Json.write(text).strip());
        tag.putString("billboard", "center");
        tag.putBoolean("see_through", true);
        // Read without a check for its presence: a missing key logs a decoding error.
        tag.putString("alignment", "center");
        display.load(tag);
        display.setPos(at);
        return display;
    }

    /** Full brightness, so a marker inside a block or in the dark is not drawn black. */
    private static CompoundTag displayTag() {
        CompoundTag tag = new CompoundTag();
        CompoundTag brightness = new CompoundTag();
        brightness.putInt("block", 15);
        brightness.putInt("sky", 15);
        tag.put("brightness", brightness);
        return tag;
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float value : values) {
            list.add(FloatTag.valueOf(value));
        }
        return list;
    }

    /**
     * Sends the entity and its data together: a display is not drawn before its data arrives. The
     * entity's id comes from the game's entity counter, so it never meets a real entity's.
     */
    private static int send(ServerPlayer player, Entity entity) {
        player.connection.send(new ClientboundAddEntityPacket(
                entity.getId(),
                entity.getUUID(),
                entity.getX(),
                entity.getY(),
                entity.getZ(),
                0.0f,
                0.0f,
                entity.getType(),
                0,
                Vec3.ZERO,
                0.0));
        List<SynchedEntityData.DataValue<?>> data = entity.getEntityData().getNonDefaultValues();
        if (data != null) {
            player.connection.send(new ClientboundSetEntityDataPacket(entity.getId(), data));
        }
        return entity.getId();
    }

    private static void remove(ServerPlayer player, int[] ids) {
        if (ids.length > 0) {
            player.connection.send(new ClientboundRemoveEntitiesPacket(ids));
        }
    }
}
