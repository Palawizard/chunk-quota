package fr.palawi.chunkquota.core.count;

import static fr.palawi.chunkquota.core.rules.GameFacts.entity;
import static fr.palawi.chunkquota.core.rules.GameFacts.state;
import static org.junit.jupiter.api.Assertions.assertEquals;

import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.config.JsonException;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.rules.GameFacts;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class OverWithMoreTest {
    private static final long CHUNK = ChunkKeys.pack(3, -2);

    private final RuleSet rules = RuleSet.read(Json.parse("""
                    [
                      {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 2},
                      {"name": "containers", "kind": "blocks", "targets": ["minecraft:hopper", "minecraft:chest"], "limit": 3},
                      {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 1},
                      {"name": "villagers", "kind": "entities", "targets": ["minecraft:villager"], "limit": 0},
                      {"name": "nether-chests", "kind": "blocks", "targets": ["minecraft:chest"], "limit": 0, "dimensions": ["minecraft:the_nether"]},
                      {"name": "doors", "kind": "blocks", "targets": ["minecraft:oak_door"], "limit": 4}
                    ]
                    """), "rules");
    private final GameFacts.Facts facts = new GameFacts.Facts();
    private final ChunkCounter<GameFacts.Type, GameFacts.Type> counter = new ChunkCounter<>(
            rules,
            rules.matcher(RuleKind.BLOCKS, facts),
            rules.matcher(RuleKind.ENTITIES, facts),
            new IncidentRegistry(rules, 200, 20),
            List.of("minecraft:the_end"),
            incident -> {});
    private final DimensionCounts<GameFacts.Type, GameFacts.Type> overworld = counter.dimension("minecraft:overworld");
    private final int[] hopper = overworld.blockRules(state("minecraft:hopper[enabled=true,facing=down]"));
    private final int[] chest =
            overworld.blockRules(state("minecraft:chest[facing=north,type=single,waterlogged=false]"));
    private final int[] stone = overworld.blockRules(state("minecraft:stone"));

    OverWithMoreTest() throws JsonException {}

    @Test
    void aBlockUnderEveryLimitIsLetThrough() {
        overworld.chunkLoaded(CHUNK, new int[] {1, 1, 0, 0, 0, 0}, 0);
        assertEquals(-1, overworld.overWithOneMore(CHUNK, hopper, stone));
    }

    @Test
    void aBlockAtTheLimitOfOneOfItsRulesGivesThatRule() {
        overworld.chunkLoaded(CHUNK, new int[] {2, 2, 0, 0, 0, 0}, 0);
        assertEquals(rules.indexOf("hoppers"), overworld.overWithOneMore(CHUNK, hopper, stone));
        assertEquals(-1, overworld.overWithOneMore(CHUNK, chest, stone), "two containers of three");
    }

    @Test
    void replacingABlockOfTheSameRuleKeepsItsCount() {
        overworld.chunkLoaded(CHUNK, new int[] {2, 3, 0, 0, 0, 0}, 0);
        assertEquals(-1, overworld.overWithOneMore(CHUNK, hopper, hopper));
        assertEquals(-1, overworld.overWithOneMore(CHUNK, chest, hopper), "a chest replacing a hopper");
    }

    @Test
    void aLimitOfZeroRefusesTheFirstOne() {
        assertEquals(
                rules.indexOf("villagers"),
                overworld.overWithOneMore(CHUNK, overworld.entityRules(entity("villager")), new int[0]));
    }

    @Test
    void anEntityIsCheckedAgainstTheCountOfItsChunk() {
        int[] cow = overworld.entityRules(entity("cow"));
        assertEquals(-1, overworld.overWithOneMore(CHUNK, cow, new int[0]));
        overworld.entityAdded(CHUNK, cow, 50, 70, -30, 0);
        assertEquals(rules.indexOf("cows"), overworld.overWithOneMore(CHUNK, cow, new int[0]));
        assertEquals(-1, overworld.overWithOneMore(ChunkKeys.pack(4, -2), cow, new int[0]));
    }

    @Test
    void bothHalvesOfABlockCountTowardsTheLimit() {
        int[] door = overworld.blockRules(state("minecraft:oak_door[half=lower]"));
        int[] doorTop = overworld.blockRules(state("minecraft:oak_door[half=upper]"));
        overworld.chunkLoaded(CHUNK, new int[] {0, 0, 0, 0, 0, 3}, 0);
        assertEquals(-1, overworld.overWith(CHUNK, new int[][] {door}, new int[][] {stone}), "one half: 4 of 4");
        assertEquals(
                rules.indexOf("doors"),
                overworld.overWith(CHUNK, new int[][] {door, doorTop}, new int[][] {stone, stone}),
                "both halves: 5 of 4");
        assertEquals(
                -1,
                overworld.overWith(CHUNK, new int[][] {door, doorTop}, new int[][] {stone, doorTop}),
                "the upper half replaces a door block");
    }

    @Test
    void aBlockReplacingAnotherOfTheSameRuleGainsNothing() {
        overworld.chunkLoaded(CHUNK, new int[] {2, 3, 0, 0, 0, 0}, 0);
        assertEquals(-1, overworld.overWith(CHUNK, new int[][] {hopper}, new int[][] {hopper}));
        assertEquals(rules.indexOf("hoppers"), overworld.overWith(CHUNK, new int[][] {hopper}, new int[][] {chest}));
    }

    @Test
    void anIgnoredDimensionAndARuleOfAnotherDimensionRefuseNothing() {
        DimensionCounts<GameFacts.Type, GameFacts.Type> end = counter.dimension("minecraft:the_end");
        assertEquals(-1, end.overWithOneMore(CHUNK, end.entityRules(entity("villager")), new int[0]));
        assertEquals(-1, overworld.overWithOneMore(CHUNK, chest, stone), "nether-chests is not counted here");
    }
}
