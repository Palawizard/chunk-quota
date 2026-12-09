package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.QuotaServer;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server run: state made before the levels load, ticked, dropped once the server stopped. */
@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Inject(method = "loadLevel", at = @At("HEAD"))
    private void chunkquota$start(CallbackInfo ci) {
        QuotaServer.start((MinecraftServer) (Object) this);
    }

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void chunkquota$tick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        QuotaServer.serverTick();
    }

    @Inject(method = "stopServer", at = @At("TAIL"))
    private void chunkquota$stop(CallbackInfo ci) {
        QuotaServer.stop();
    }
}
