package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.BlockRefusals;
import fr.palawi.chunkquota.mc.HookTrace;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Block placements from an item: players, and dispensers (no player). The placement is refused at
 * {@code placeBlock}, where the state to place is known and nothing is placed yet.
 */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Inject(method = "place", at = @At("HEAD"))
    private void chunkquota$place(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (HookTrace.enabled() && !context.getLevel().isClientSide()) {
            HookTrace.reached(
                    "block-item-place:" + (context.getPlayer() == null ? "no-player" : "player"),
                    context.getItemInHand() + " at " + context.getClickedPos().toShortString());
        }
    }

    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void chunkquota$refuse(BlockPlaceContext context, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (BlockRefusals.refuse(context, state)) {
            cir.setReturnValue(false);
        }
    }
}
