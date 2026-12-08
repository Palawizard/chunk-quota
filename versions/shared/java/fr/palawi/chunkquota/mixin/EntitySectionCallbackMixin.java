package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.HookTrace;
import fr.palawi.chunkquota.mc.QuotaServer;
import java.util.Locale;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The per-entity callback of the server's entity sections. {@code onMove} runs on every move and
 * switches the entity's section when it crosses one; {@code onRemove} runs for every removal:
 * killed, discarded, unloaded with its chunk or its player, or gone to another dimension.
 */
@Mixin(targets = "net.minecraft.world.level.entity.PersistentEntitySectionManager$Callback")
abstract class EntitySectionCallbackMixin {
    @Shadow
    @Final
    private EntityAccess entity;

    @Shadow
    private long currentSectionKey;

    @Unique
    private long chunkquota$sectionBeforeMove;

    @Inject(method = "onMove", at = @At("HEAD"))
    private void chunkquota$beforeMove(CallbackInfo ci) {
        chunkquota$sectionBeforeMove = currentSectionKey;
    }

    @Inject(method = "onMove", at = @At("RETURN"))
    private void chunkquota$afterMove(CallbackInfo ci) {
        long before = chunkquota$sectionBeforeMove;
        if (SectionPos.x(before) == SectionPos.x(currentSectionKey)
                && SectionPos.z(before) == SectionPos.z(currentSectionKey)) {
            return;
        }
        if (entity instanceof Entity real) {
            QuotaServer.entityMoved(real, currentSectionKey);
        }
        if (HookTrace.enabled()) {
            HookTrace.reached(
                    "entity-chunk-change",
                    chunkquota$describe() + " from chunk " + SectionPos.x(before) + " " + SectionPos.z(before) + " to "
                            + SectionPos.x(currentSectionKey) + " " + SectionPos.z(currentSectionKey));
        }
    }

    @Inject(method = "onRemove", at = @At("HEAD"))
    private void chunkquota$removed(Entity.RemovalReason reason, CallbackInfo ci) {
        if (HookTrace.enabled()) {
            HookTrace.reached("entity-remove:" + reason.name().toLowerCase(Locale.ROOT), chunkquota$describe());
        }
        if (entity instanceof Entity real) {
            QuotaServer.entityRemoved(real, reason);
        }
    }

    @Unique
    private String chunkquota$describe() {
        if (entity instanceof Entity real) {
            return EntityType.getKey(real.getType()) + " at "
                    + real.blockPosition().toShortString();
        }
        return String.valueOf(entity);
    }
}
