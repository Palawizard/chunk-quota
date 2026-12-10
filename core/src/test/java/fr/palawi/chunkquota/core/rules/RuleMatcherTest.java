package fr.palawi.chunkquota.core.rules;

import static fr.palawi.chunkquota.core.rules.GameFacts.block;
import static fr.palawi.chunkquota.core.rules.GameFacts.entity;
import static fr.palawi.chunkquota.core.rules.GameFacts.state;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.config.JsonException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RuleMatcherTest {
    private static final RuleSet RULES = rules();

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [
                              {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 48},
                              {"name": "farm-animals", "kind": "entities", "targets": ["minecraft:cow", "minecraft:mooshroom"], "limit": 60},
                              {"name": "skeletons", "kind": "entities", "targets": ["#minecraft:skeletons"], "limit": 10},
                              {"name": "monsters", "kind": "entities", "targets": ["monster"], "limit": 70},
                              {"name": "creatures", "kind": "entities", "targets": ["creature"], "limit": 80},
                              {"name": "water", "kind": "entities", "targets": ["axolotls", "underground_water_creature", "water_ambient"], "limit": 30},
                              {"name": "beds", "kind": "blocks", "targets": ["#minecraft:beds"], "limit": 4},
                              {"name": "block-entities", "kind": "blocks", "targets": ["block_entities"], "limit": 1024}
                            ]
                            """), "rules");
        } catch (JsonException e) {
            throw new IllegalStateException(e);
        }
    }

    private final GameFacts.Facts facts = new GameFacts.Facts();
    private final RuleMatcher<GameFacts.Type> entities = RULES.matcher(RuleKind.ENTITIES, facts);
    private final RuleMatcher<GameFacts.Type> blocks = RULES.matcher(RuleKind.BLOCKS, facts);

    private static int[] indexes(String... names) {
        int[] out = new int[names.length];
        for (int i = 0; i < names.length; i++) {
            out[i] = RULES.indexOf(names[i]);
        }
        return out;
    }

    @Test
    void matchesEntityIdsTagsAndCategories() {
        assertArrayEquals(indexes("farm-animals", "creatures"), entities.rulesFor(entity("cow")));
        assertArrayEquals(indexes("farm-animals", "creatures"), entities.rulesFor(entity("mooshroom")));
        assertArrayEquals(indexes("skeletons", "monsters"), entities.rulesFor(entity("skeleton")));
        assertArrayEquals(indexes("skeletons", "monsters"), entities.rulesFor(entity("wither_skeleton")));
        assertArrayEquals(indexes("monsters"), entities.rulesFor(entity("zombie")));
        assertArrayEquals(indexes("monsters"), entities.rulesFor(entity("pillager")));
        assertArrayEquals(indexes("water"), entities.rulesFor(entity("axolotl")));
        assertArrayEquals(indexes("water"), entities.rulesFor(entity("glow_squid")));
        assertArrayEquals(indexes("water"), entities.rulesFor(entity("cod")));
    }

    @Test
    void leavesOutEntitiesNoRuleNames() {
        // The game puts villagers in the misc category, not with the creatures.
        for (String id : new String[] {"villager", "bat", "armor_stand", "item_frame", "chest_minecart"}) {
            assertArrayEquals(new int[0], entities.rulesFor(entity(id)), id);
        }
    }

    @Test
    void matchesBlockIdsTagsAndTheBlockEntityGroup() {
        assertArrayEquals(indexes("hoppers", "block-entities"), blocks.rulesFor(block("hopper")));
        assertArrayEquals(indexes("beds", "block-entities"), blocks.rulesFor(block("white_bed")));
        assertArrayEquals(indexes("beds", "block-entities"), blocks.rulesFor(block("red_bed")));
        for (String id : new String[] {"chest", "spawner", "furnace", "oak_sign"}) {
            assertArrayEquals(indexes("block-entities"), blocks.rulesFor(block(id)), id);
        }
        for (String id : new String[] {"stone", "glass", "oak_door"}) {
            assertArrayEquals(new int[0], blocks.rulesFor(block(id)), id);
        }
    }

    @Test
    void keepsEachKindToItsRules() {
        RuleSet mixed = new RuleSet(List.of(
                new Rule("cows", RuleKind.ENTITIES, List.of(new Target(Target.Type.ID, "minecraft:cow")), 1, List.of()),
                new Rule(
                        "block-entities",
                        RuleKind.BLOCKS,
                        List.of(new Target(Target.Type.GROUP, "block_entities")),
                        1,
                        List.of())));
        assertArrayEquals(new int[0], mixed.matcher(RuleKind.BLOCKS, facts).rulesFor(entity("cow")));
        assertArrayEquals(new int[0], mixed.matcher(RuleKind.ENTITIES, facts).rulesFor(block("hopper")));
    }

    @Test
    void worksOutEachKeyOnce() {
        GameFacts.Type cow = entity("cow");
        int[] first = entities.rulesFor(cow);
        int asked = facts.asked.get(cow);
        for (int i = 0; i < 100; i++) {
            assertSame(first, entities.rulesFor(cow));
        }
        assertEquals(asked, facts.asked.get(cow));
    }

    @Test
    void keysMatchingTheSameRulesShareOneArray() {
        assertSame(
                blocks.rulesFor(state("minecraft:hopper[enabled=true,facing=down]")),
                blocks.rulesFor(state("minecraft:hopper[enabled=false,facing=down]")));
        assertSame(entities.rulesFor(entity("cow")), entities.rulesFor(entity("mooshroom")));
        blocks.clear();
        assertSame(
                blocks.rulesFor(state("minecraft:hopper[enabled=true,facing=north]")),
                blocks.rulesFor(state("minecraft:hopper[enabled=false,facing=north]")));
    }

    @Test
    void readsTagsAgainAfterAClear() {
        GameFacts.Type stone = block("stone");
        Set<String> tags = new HashSet<>(stone.tags());
        GameFacts.Type reloaded = new GameFacts.Type(stone.id(), stone.category(), stone.blockEntity(), tags);
        assertArrayEquals(new int[0], blocks.rulesFor(reloaded));
        // A datapack reload adds stone to the beds tag.
        tags.add("minecraft:beds");
        assertArrayEquals(new int[0], blocks.rulesFor(reloaded));
        blocks.clear();
        assertArrayEquals(indexes("beds"), blocks.rulesFor(reloaded));
    }
}
