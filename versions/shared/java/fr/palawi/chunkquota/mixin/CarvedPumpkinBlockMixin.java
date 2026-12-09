package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.state.pattern.BlockPattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A built iron golem or snow golem: its blocks are used up. */
@Mixin(CarvedPumpkinBlock.class)
abstract class CarvedPumpkinBlockMixin {
    @Inject(method = "spawnGolemInWorld", at = @At("HEAD"))
    private static void chunkquota$enterGolem(
            Level level, BlockPattern.BlockPatternMatch match, Entity golem, BlockPos pos, CallbackInfo ci) {
        EntityAdds.TRACKER.enterSpared();
    }

    @Inject(method = "spawnGolemInWorld", at = @At("RETURN"))
    private static void chunkquota$exitGolem(
            Level level, BlockPattern.BlockPatternMatch match, Entity golem, BlockPos pos, CallbackInfo ci) {
        EntityAdds.TRACKER.exitSpared();
    }
}
