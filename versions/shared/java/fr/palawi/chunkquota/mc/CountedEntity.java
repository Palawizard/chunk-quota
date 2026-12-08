package fr.palawi.chunkquota.mc;

/**
 * An entity with what it was counted for, added to {@code Entity} by a mixin. Null when the entity
 * counts for no rule, is exempt, or was counted by a config that is no longer in use.
 */
public interface CountedEntity {
    EntityCount chunkquota$count();

    void chunkquota$count(EntityCount count);
}
