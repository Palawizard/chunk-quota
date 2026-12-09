package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.rules.TargetFacts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockState;

/** What the game knows about a block state, for block rules (RULE-01). */
final class BlockStateFacts implements TargetFacts<BlockState> {
    static final BlockStateFacts INSTANCE = new BlockStateFacts();

    private BlockStateFacts() {}

    @Override
    public String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    @Override
    public boolean hasTag(BlockState state, String tag) {
        return state.is(TagKey.create(Registries.BLOCK, Game.id(tag)));
    }

    @Override
    public boolean inGroup(BlockState state, String group) {
        return group.equals("block_entities") && state.hasBlockEntity();
    }

    @Override
    public boolean knownId(String id) {
        return BuiltInRegistries.BLOCK.containsKey(Game.id(id));
    }

    @Override
    public boolean knownTag(String tag) {
        // A tag a datapack reload dropped stays in the registry's tag map; the holders lose it.
        var key = TagKey.create(Registries.BLOCK, Game.id(tag));
        return BuiltInRegistries.BLOCK.holders().anyMatch(holder -> holder.is(key));
    }
}
