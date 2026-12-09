package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.QuotaServer;
import net.minecraft.server.ReloadableServerResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tags are bound again after a datapack reload ({@code /reload}). */
@Mixin(ReloadableServerResources.class)
abstract class ReloadableServerResourcesMixin {
    @Inject(method = "updateRegistryTags()V", at = @At("TAIL"))
    private void chunkquota$tagsUpdated(CallbackInfo ci) {
        QuotaServer.tagsChanged();
    }
}
