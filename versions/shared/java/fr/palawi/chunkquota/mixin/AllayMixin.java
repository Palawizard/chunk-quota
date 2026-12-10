package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import net.minecraft.world.entity.animal.allay.Allay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A duplicated allay: the amethyst shard is used up. */
@Mixin(Allay.class)
abstract class AllayMixin {
    @Inject(method = "duplicateAllay", at = @At("HEAD"))
    private void chunkquota$enterDuplication(CallbackInfo ci) {
        EntityAdds.TRACKER.enterSpared();
    }

    @Inject(method = "duplicateAllay", at = @At("RETURN"))
    private void chunkquota$exitDuplication(CallbackInfo ci) {
        EntityAdds.TRACKER.exitSpared();
    }
}
