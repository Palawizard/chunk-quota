package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A pig or a villager struck by lightning becomes a zombified piglin or a witch without {@code
 * convertTo}: the old mob is removed even when the new one is not added.
 */
@Mixin({Pig.class, Villager.class})
abstract class LightningConversionMixin {
    @Inject(method = "thunderHit", at = @At("HEAD"))
    private void chunkquota$enterThunderHit(ServerLevel level, LightningBolt lightning, CallbackInfo ci) {
        EntityAdds.TRACKER.enterSpared();
    }

    @Inject(method = "thunderHit", at = @At("RETURN"))
    private void chunkquota$exitThunderHit(ServerLevel level, LightningBolt lightning, CallbackInfo ci) {
        EntityAdds.TRACKER.exitSpared();
    }
}
