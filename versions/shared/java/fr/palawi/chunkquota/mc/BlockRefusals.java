package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.Permission;
import fr.palawi.chunkquota.core.alert.AlertMessages;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Refuses a block a player places (DENY-02) when it would put its chunk over a block rule's limit.
 * Anything else that places blocks is let through, and so are players with {@code
 * chunkquota.bypass}. The player keeps the item, the client is told again what its slots and the
 * blocks around the placement hold, and gets an action bar message. Server thread only.
 */
public final class BlockRefusals {
    private BlockRefusals() {}

    /** Whether the game must not place this block; called before it does. */
    public static boolean refuse(BlockPlaceContext context, BlockState state) {
        QuotaServer quota = QuotaServer.onServerThread();
        if (quota == null
                || !quota.config().denyBlocks()
                || !(context.getPlayer() instanceof ServerPlayer player)
                || !(context.getLevel() instanceof ServerLevel level)) {
            return false;
        }
        DimensionCounts<BlockState, EntityType<?>> dimension = quota.dimension(level);
        int[] rules = dimension.blockRules(state);
        if (rules.length == 0) {
            return false;
        }
        BlockPos pos = context.getClickedPos();
        BlockPos otherPos = otherHalf(pos, state);
        int[][] added;
        int[][] replaced;
        if (otherPos == null) {
            added = new int[][] {rules};
            replaced = new int[][] {dimension.blockRules(level.getBlockState(pos))};
        } else {
            added = new int[][] {rules, dimension.blockRules(otherHalfState(state))};
            replaced = new int[][] {
                dimension.blockRules(level.getBlockState(pos)), dimension.blockRules(level.getBlockState(otherPos))
            };
        }
        long chunk = ChunkScan.chunkOf(pos);
        int rule = dimension.overWith(chunk, added, replaced);
        if (rule < 0 || ChunkQuotaMod.permissions().has(player, Permission.BYPASS)) {
            return false;
        }
        int limit = quota.config().rules().get(rule).limit();
        quota.actions()
                .refused(dimension.id(), chunk, quota.config().rules().get(rule).name(), quota.now());
        resync(player, level, pos);
        if (quota.actions().notice(player.getUUID(), quota.now())) {
            player.displayClientMessage(
                    Component.translatable(state.getBlock().getDescriptionId())
                            .append(AlertMessages.limitReached(limit)),
                    true);
        }
        return true;
    }

    /** The other block a door, a tall plant or a bed places with this one; null for one block. */
    private static BlockPos otherHalf(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return pos.above();
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        }
        return null;
    }

    private static BlockState otherHalfState(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        }
        return state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD);
    }

    /** The client placed the block and used the item already: it gets back the server's view. */
    private static void resync(ServerPlayer player, ServerLevel level, BlockPos pos) {
        player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
        for (Direction direction : Direction.values()) {
            player.connection.send(new ClientboundBlockUpdatePacket(level, pos.relative(direction)));
        }
        player.containerMenu.sendAllDataToRemote();
    }
}
