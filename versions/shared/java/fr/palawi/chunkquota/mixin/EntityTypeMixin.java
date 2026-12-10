package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import fr.palawi.chunkquota.mc.SpawnEggRefund;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Spawns from an item: a mob let out of a bucket is spared (the bucket is emptied anyway), and a
 * spawn egg in a dispenser is given back when its mob is refused (the dispenser uses it up after).
 */
@Mixin(EntityType.class)
abstract class EntityTypeMixin {
    @Inject(
            method = "spawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/entity/MobSpawnType;ZZ)Lnet/minecraft/world/entity/Entity;",
            at = @At("HEAD"))
    private void chunkquota$enterItemSpawn(
            ServerLevel level,
            ItemStack stack,
            Player player,
            BlockPos pos,
            MobSpawnType reason,
            boolean alignPosition,
            boolean invertY,
            CallbackInfoReturnable<Entity> cir) {
        if (reason == MobSpawnType.BUCKET) {
            EntityAdds.TRACKER.enterSpared();
        } else if (reason == MobSpawnType.DISPENSER && stack != null && stack.getItem() instanceof SpawnEggItem) {
            SpawnEggRefund.start(stack);
        }
    }

    @Inject(
            method = "spawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;"
                    + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/entity/MobSpawnType;ZZ)Lnet/minecraft/world/entity/Entity;",
            at = @At("RETURN"))
    private void chunkquota$exitItemSpawn(
            ServerLevel level,
            ItemStack stack,
            Player player,
            BlockPos pos,
            MobSpawnType reason,
            boolean alignPosition,
            boolean invertY,
            CallbackInfoReturnable<Entity> cir) {
        if (reason == MobSpawnType.BUCKET) {
            EntityAdds.TRACKER.exitSpared();
        } else if (reason == MobSpawnType.DISPENSER && stack != null && stack.getItem() instanceof SpawnEggItem) {
            SpawnEggRefund.endBeforeUse();
        }
    }
}
