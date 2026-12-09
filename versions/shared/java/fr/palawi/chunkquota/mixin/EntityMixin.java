package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.CountedEntity;
import fr.palawi.chunkquota.mc.EntityCount;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Keeps on each entity what it was counted for (see {@link CountedEntity}). */
@Mixin(Entity.class)
abstract class EntityMixin implements CountedEntity {
    @Unique
    private EntityCount chunkquota$count;

    @Override
    public EntityCount chunkquota$count() {
        return chunkquota$count;
    }

    @Override
    public void chunkquota$count(EntityCount count) {
        chunkquota$count = count;
    }
}
