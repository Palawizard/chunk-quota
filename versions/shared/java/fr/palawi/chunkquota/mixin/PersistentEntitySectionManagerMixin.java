package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import fr.palawi.chunkquota.mc.HookTrace;
import fr.palawi.chunkquota.mc.QuotaServer;
import fr.palawi.chunkquota.mc.Refusals;
import fr.palawi.chunkquota.mc.Removals;
import java.util.stream.Stream;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Entities added to a server level (only server levels use this manager). Every add ends in
 * {@code addEntity(entity, loadedFromDisk)}: fresh spawns, teleports, chunks loaded from disk, and
 * the entities of world generation, which the game adds as new ones.
 */
@Mixin(PersistentEntitySectionManager.class)
abstract class PersistentEntitySectionManagerMixin {
    @Inject(
            method = "addEntity(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void chunkquota$refuse(EntityAccess access, boolean loadedFromDisk, CallbackInfoReturnable<Boolean> cir) {
        if (access instanceof Entity entity && Refusals.refuseEntity(entity, loadedFromDisk)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "addEntity(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z", at = @At("RETURN"))
    private void chunkquota$added(EntityAccess access, boolean loadedFromDisk, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || !(access instanceof Entity entity)) {
            return;
        }
        if (HookTrace.enabled()) {
            HookTrace.reached(
                    "entity-add:" + EntityAdds.TRACKER.sourceOf(loadedFromDisk).id(),
                    EntityType.getKey(entity.getType()) + " at "
                            + entity.blockPosition().toShortString());
        }
        QuotaServer.entityAdded(entity);
        if (loadedFromDisk) {
            Removals.entityLoaded(entity);
        }
    }

    @Inject(method = "addWorldGenChunkEntities", at = @At("HEAD"))
    private void chunkquota$enterWorldGeneration(Stream<?> entities, CallbackInfo ci) {
        EntityAdds.TRACKER.enterWorldGeneration();
    }

    @Inject(method = "addWorldGenChunkEntities", at = @At("RETURN"))
    private void chunkquota$exitWorldGeneration(Stream<?> entities, CallbackInfo ci) {
        EntityAdds.TRACKER.exitWorldGeneration();
    }
}
