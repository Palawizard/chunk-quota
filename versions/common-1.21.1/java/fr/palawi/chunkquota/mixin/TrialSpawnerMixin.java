package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A trial spawner counts a mob as spawned once the add is asked, and forgets it at once when it is
 * not in the level: a refused mob would count as beaten, and the spawner would give its reward
 * without a fight.
 */
@Mixin(TrialSpawner.class)
abstract class TrialSpawnerMixin {
    @Inject(method = "spawnMob", at = @At("HEAD"))
    private void chunkquota$enterSpawnMob(ServerLevel level, BlockPos pos, CallbackInfoReturnable<Optional<UUID>> cir) {
        EntityAdds.TRACKER.enterSpared();
    }

    @Inject(method = "spawnMob", at = @At("RETURN"))
    private void chunkquota$exitSpawnMob(ServerLevel level, BlockPos pos, CallbackInfoReturnable<Optional<UUID>> cir) {
        EntityAdds.TRACKER.exitSpared();
    }
}
