package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.mixin.LivingEntityInvoker;
import fr.palawi.chunkquota.mixin.VehicleEntityInvoker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;

/**
 * Removes an entity with what it carries (REM-01): its inventory, its equipment with a guaranteed
 * drop, and itself as an item for vehicles and decorations; no loot table and no experience.
 * Drops follow {@code doEntityDrops}. One copy per version.
 */
final class EntityDrops {
    private EntityDrops() {}

    /** The ender dragon and the wither: removing them would break the fight or its reward. */
    static boolean neverRemoved(Entity entity) {
        return entity instanceof EnderDragon || entity instanceof WitherBoss;
    }

    static void remove(Entity entity, ServerLevel level) {
        boolean drops = level.getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS);
        if (entity instanceof MinecartTNT minecart) {
            // destroy(DamageSource) would prime the TNT of a moving minecart; destroy(Item) only drops it.
            minecart.destroy(Items.TNT_MINECART);
        } else if (entity instanceof VehicleEntity vehicle) {
            // Drops the vehicle, and the contents of a chest boat or minecart, under doEntityDrops.
            ((VehicleEntityInvoker) vehicle)
                    .chunkquota$destroy(level.damageSources().generic());
        } else if (entity instanceof BlockAttachedEntity attached) {
            // Item frames and paintings check doEntityDrops themselves.
            attached.dropItem(null);
            attached.discard();
        } else if (entity instanceof ArmorStand stand) {
            if (drops) {
                dropArmorStand(stand);
            }
            stand.discard();
        } else if (entity instanceof LivingEntity living) {
            if (drops) {
                dropCarried(living);
            }
            living.discard();
        } else {
            entity.discard();
        }
    }

    private static void dropArmorStand(ArmorStand stand) {
        stand.spawnAtLocation(new ItemStack(Items.ARMOR_STAND));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack item = stand.getItemBySlot(slot);
            if (!item.isEmpty()) {
                stand.spawnAtLocation(item);
                stand.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    /**
     * What the game drops for the mob outside its loot table: saddles, horse and allay inventories,
     * then the equipment it picked up or was given, then the inventory of villagers and piglins.
     */
    private static void dropCarried(LivingEntity living) {
        ((LivingEntityInvoker) living).chunkquota$dropEquipment();
        if (living instanceof Mob mob) {
            mob.dropPreservedEquipment();
        }
        if (living instanceof InventoryCarrier carrier) {
            carrier.getInventory().removeAllItems().forEach(living::spawnAtLocation);
        }
    }
}
