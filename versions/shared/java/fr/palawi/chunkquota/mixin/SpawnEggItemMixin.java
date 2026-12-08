package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.HookTrace;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player using a spawn egg on a block. */
@Mixin(SpawnEggItem.class)
abstract class SpawnEggItemMixin {
    @Inject(method = "useOn", at = @At("HEAD"))
    private void chunkquota$useOn(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (HookTrace.enabled() && !context.getLevel().isClientSide()) {
            HookTrace.reached(
                    "spawn-egg-use",
                    context.getItemInHand() + " on " + context.getClickedPos().toShortString());
        }
    }
}
