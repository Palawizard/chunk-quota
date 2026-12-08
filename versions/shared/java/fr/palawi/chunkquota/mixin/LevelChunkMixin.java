package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.HookTrace;
import fr.palawi.chunkquota.mc.QuotaServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Block changes and chunk load and unload. {@code setBlockState} returns the old state only when
 * the block really changed, on every loader. {@code setLoaded} turns true once the chunk is full
 * (its blocks final) and false when it unloads, both on the server thread.
 */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(
            method =
                    "setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"))
    private void chunkquota$blockChanged(
            BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
        BlockState old = cir.getReturnValue();
        if (old == null) {
            return;
        }
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (HookTrace.enabled() && chunk.getLevel() instanceof ServerLevel) {
            HookTrace.reached("block-change", old + " to " + state + " at " + pos.toShortString());
        }
        QuotaServer.blockChanged(chunk, pos, old, state);
    }

    @Inject(method = "setLoaded", at = @At("TAIL"))
    private void chunkquota$loadedChanged(boolean loaded, CallbackInfo ci) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (HookTrace.enabled() && chunk.getLevel() instanceof ServerLevel) {
            HookTrace.reached(
                    loaded ? "chunk-load" : "chunk-unload", chunk.getPos().toString());
        }
        if (loaded) {
            QuotaServer.chunkLoaded(chunk);
        } else {
            QuotaServer.chunkUnloaded(chunk);
        }
    }
}
