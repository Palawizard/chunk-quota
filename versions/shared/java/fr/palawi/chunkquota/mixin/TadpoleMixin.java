package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import net.minecraft.world.entity.animal.frog.Tadpole;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A tadpole grows into a frog without {@code convertTo}: the tadpole is removed even when the frog is not added. */
@Mixin(Tadpole.class)
abstract class TadpoleMixin {
    @Inject(method = "ageUp()V", at = @At("HEAD"))
    private void chunkquota$enterAgeUp(CallbackInfo ci) {
        EntityAdds.TRACKER.enterSpared();
    }

    @Inject(method = "ageUp()V", at = @At("RETURN"))
    private void chunkquota$exitAgeUp(CallbackInfo ci) {
        EntityAdds.TRACKER.exitSpared();
    }
}
