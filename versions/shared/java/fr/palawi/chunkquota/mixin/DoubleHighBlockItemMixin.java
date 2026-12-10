package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.BlockRefusals;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Its {@code placeBlock} changes the world before or instead of {@code BlockItem}'s: refused first. */
@Mixin(DoubleHighBlockItem.class)
abstract class DoubleHighBlockItemMixin {
    @Inject(method = "placeBlock", at = @At("HEAD"), cancellable = true)
    private void chunkquota$refuse(BlockPlaceContext context, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (BlockRefusals.refuse(context, state)) {
            cir.setReturnValue(false);
        }
    }
}
