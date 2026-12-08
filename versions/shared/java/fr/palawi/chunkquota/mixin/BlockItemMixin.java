package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.HookTrace;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Block placements from an item: players, and dispensers (no player). */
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
}
