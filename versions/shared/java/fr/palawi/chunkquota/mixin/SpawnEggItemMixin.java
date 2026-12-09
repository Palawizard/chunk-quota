package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.HookTrace;
import fr.palawi.chunkquota.mc.SpawnEggRefund;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The three uses of a spawn egg by a player: on a block, on a fluid, and on a mob of its type. */
@Mixin(SpawnEggItem.class)
abstract class SpawnEggItemMixin {
    @Inject(method = "useOn", at = @At("HEAD"))
    private void chunkquota$useOn(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (!context.getLevel().isClientSide()) {
            if (HookTrace.enabled()) {
                HookTrace.reached(
                        "spawn-egg-use",
                        context.getItemInHand() + " on "
                                + context.getClickedPos().toShortString());
            }
            SpawnEggRefund.start(context.getItemInHand());
        }
    }

    @Inject(method = "useOn", at = @At("RETURN"))
    private void chunkquota$usedOn(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (!context.getLevel().isClientSide()) {
            SpawnEggRefund.end();
        }
    }

    @Inject(method = "use", at = @At("HEAD"))
    private void chunkquota$use(
            Level level,
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (!level.isClientSide()) {
            SpawnEggRefund.start(player.getItemInHand(hand));
        }
    }

    @Inject(method = "use", at = @At("RETURN"))
    private void chunkquota$used(
            Level level,
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (!level.isClientSide()) {
            SpawnEggRefund.end();
        }
    }

    @Inject(method = "spawnOffspringFromSpawnEgg", at = @At("HEAD"))
    private void chunkquota$offspring(
            Player player,
            Mob parent,
            EntityType<? extends Mob> type,
            ServerLevel level,
            Vec3 pos,
            ItemStack stack,
            CallbackInfoReturnable<Optional<Mob>> cir) {
        SpawnEggRefund.start(stack);
    }

    @Inject(method = "spawnOffspringFromSpawnEgg", at = @At("RETURN"))
    private void chunkquota$offspringDone(
            Player player,
            Mob parent,
            EntityType<? extends Mob> type,
            ServerLevel level,
            Vec3 pos,
            ItemStack stack,
            CallbackInfoReturnable<Optional<Mob>> cir) {
        SpawnEggRefund.end();
    }
}
