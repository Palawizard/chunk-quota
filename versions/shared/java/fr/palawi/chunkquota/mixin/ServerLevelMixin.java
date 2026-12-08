package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAddSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the adds of an entity that arrives through a portal or a cross-dimension teleport. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    @Inject(method = "addDuringTeleport", at = @At("HEAD"))
    private void chunkquota$enterTeleport(Entity entity, CallbackInfo ci) {
        EntityAddSource.enterTeleport();
    }

    @Inject(method = "addDuringTeleport", at = @At("RETURN"))
    private void chunkquota$exitTeleport(Entity entity, CallbackInfo ci) {
        EntityAddSource.exitTeleport();
    }
}
