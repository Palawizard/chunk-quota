package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.rules.TargetFacts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

/** What the game knows about an entity type, for entity rules (RULE-01). */
final class EntityTypeFacts implements TargetFacts<EntityType<?>> {
    static final EntityTypeFacts INSTANCE = new EntityTypeFacts();

    private EntityTypeFacts() {}

    @Override
    public String id(EntityType<?> type) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
    }

    @Override
    public boolean hasTag(EntityType<?> type, String tag) {
        return type.is(TagKey.create(Registries.ENTITY_TYPE, Game.id(tag)));
    }

    @Override
    public boolean inGroup(EntityType<?> type, String group) {
        return type.getCategory().getName().equals(group);
    }

    @Override
    public boolean knownId(String id) {
        return BuiltInRegistries.ENTITY_TYPE.containsKey(Game.id(id));
    }

    @Override
    public boolean knownTag(String tag) {
        // A tag a datapack reload dropped stays in the registry's tag map; the holders lose it.
        var key = TagKey.create(Registries.ENTITY_TYPE, Game.id(tag));
        return BuiltInRegistries.ENTITY_TYPE.holders().anyMatch(holder -> holder.is(key));
    }
}
