package fr.palawi.chunkquota.core.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.config.JsonException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RuleSetTest {
    private static RuleSet read(String rulesJson) throws JsonException {
        return RuleSet.read(Json.parse(rulesJson), "rules");
    }

    private static String error(String rulesJson) {
        return assertThrows(JsonException.class, () -> read(rulesJson)).getMessage();
    }

    @Test
    void unknownTargetsNamesTheIdsAndTagsTheGameDoesNotKnow() throws JsonException {
        RuleSet rules = read("""
                [
                  {"name": "beds", "kind": "blocks", "targets": ["minecraft:hoppers", "#minecraft:beds", "block_entities", "minecraft:cow"], "limit": 4},
                  {"name": "cows", "kind": "entities", "targets": ["minecraft:cow", "#minecraft:cowz", "somemod:yak", "#minecraft:beds"], "limit": 4}
                ]
                """);
        assertEquals(
                List.of(
                        "beds minecraft:hoppers",
                        "beds minecraft:cow",
                        "cows #minecraft:cowz",
                        "cows somemod:yak",
                        "cows #minecraft:beds"),
                rules.unknownTargets(GameFacts.Facts.blocks(), GameFacts.Facts.entities()));
    }

    @Test
    void readsEveryKindOfTarget() throws JsonException {
        RuleSet rules = read("""
                [
                  {"name": "farm-animals", "kind": "entities", "targets": ["minecraft:cow", "#minecraft:skeletons", "monster"], "limit": 60},
                  {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper", "#c:chests", "block_entities"], "limit": 0,
                   "dimensions": ["minecraft:overworld", "minecraft:the_nether"]}
                ]
                """);
        assertEquals(2, rules.size());
        Rule animals = rules.get(0);
        assertEquals("farm-animals", animals.name());
        assertEquals(RuleKind.ENTITIES, animals.kind());
        assertEquals(
                List.of(
                        new Target(Target.Type.ID, "minecraft:cow"),
                        new Target(Target.Type.TAG, "minecraft:skeletons"),
                        new Target(Target.Type.GROUP, "monster")),
                animals.targets());
        assertEquals(60, animals.limit());
        assertEquals(List.of(), animals.dimensions());
        Rule hoppers = rules.get(1);
        assertEquals(RuleKind.BLOCKS, hoppers.kind());
        assertEquals("#c:chests", hoppers.targets().get(1).toString());
        assertEquals(0, hoppers.limit());
        assertEquals(List.of("minecraft:overworld", "minecraft:the_nether"), hoppers.dimensions());
        assertEquals(1, rules.indexOf("hoppers"));
        assertEquals(-1, rules.indexOf("villagers"));
    }

    @Test
    void readsAnEmptyList() throws JsonException {
        assertEquals(0, read("[]").size());
    }

    @Test
    void allowsUnknownKeysAndDropsRepeatedTargets() throws JsonException {
        Rule rule = read("""
                        [{"name": "cows", "kind": "entities", "targets": ["minecraft:cow", "minecraft:cow"], "limit": 5,
                          "dimensions": ["minecraft:overworld", "minecraft:overworld"], "note": "kept by the config"}]
                        """).get(0);
        assertEquals(1, rule.targets().size());
        assertEquals(List.of("minecraft:overworld"), rule.dimensions());
    }

    @Test
    void appliesInItsDimensionsOnly() throws JsonException {
        RuleSet rules = read("""
                [{"name": "a", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 1},
                 {"name": "b", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 1, "dimensions": ["minecraft:the_end"]}]
                """);
        assertTrue(rules.get(0).appliesIn("minecraft:the_end"));
        assertTrue(rules.get(1).appliesIn("minecraft:the_end"));
        assertEquals(false, rules.get(1).appliesIn("minecraft:overworld"));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{} | rules must be a list of rules",
                "[1] | rules[0] must be an object",
                "[{'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1}] | rules[0].name is missing",
                "[{'name': '', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1}] | rules[0].name must be a non-empty string",
                "[{'name': 'two words', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1}] | rules[0].name must use only letters, digits and _ . + -",
                "[{'name': 'a', 'kind': 'items', 'targets': ['minecraft:hopper'], 'limit': 1}] | rules[0].kind must be \"entities\" or \"blocks\"",
                "[{'name': 'a', 'kind': 'blocks', 'targets': 'minecraft:hopper', 'limit': 1}] | rules[0].targets must be a list",
                "[{'name': 'a', 'kind': 'blocks', 'targets': [], 'limit': 1}] | rules[0].targets must list at least one target",
                "[{'name': 'a', 'kind': 'blocks', 'targets': [7], 'limit': 1}] | rules[0].targets[0] must be a string",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper']}] | rules[0].limit is missing",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': -1}] | rules[0].limit must be a whole number from 0 to 1000000",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 2.5}] | rules[0].limit must be a whole number from 0 to 1000000",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1000001}] | rules[0].limit must be a whole number from 0 to 1000000",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': '5'}] | rules[0].limit must be a whole number from 0 to 1000000",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1, 'dimensions': []}] | rules[0].dimensions must list at least one dimension, or be left out for all",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1, 'dimensions': ['overworld']}] | rules[0].dimensions[0] must be a dimension id such as \"minecraft:overworld\"",
                "[{'name': 'a', 'kind': 'blocks', 'targets': ['minecraft:hopper'], 'limit': 1}, {'name': 'a', 'kind': 'entities', 'targets': ['minecraft:cow'], 'limit': 1}] | rules[1].name \"a\" is already used by rules[0]",
            })
    void namesTheKeyOfAnError(String rulesJson, String message) {
        assertEquals(message, error(rulesJson.replace('\'', '"')));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "entities | cow | \"cow\" is not an id with its namespace (\"minecraft:cow\"), a tag (\"#namespace:path\") or one of monster, creature, ambient, axolotls, underground_water_creature, water_creature, water_ambient, misc",
                "blocks | monster | \"monster\" is not an id with its namespace (\"minecraft:hopper\"), a tag (\"#namespace:path\") or one of block_entities",
                "entities | block_entities | \"block_entities\" is not an id with its namespace (\"minecraft:cow\"), a tag (\"#namespace:path\") or one of monster, creature, ambient, axolotls, underground_water_creature, water_creature, water_ambient, misc",
                "blocks | #beds | \"#beds\" is not a tag such as \"#minecraft:beds\"",
                "blocks | Minecraft:Hopper | \"Minecraft:Hopper\" is not an id with its namespace (\"minecraft:hopper\"), a tag (\"#namespace:path\") or one of block_entities",
            })
    void refusesATargetOutsideItsKind(String kind, String target, String message) {
        String json =
                "[{\"name\": \"a\", \"kind\": \"" + kind + "\", \"targets\": [\"" + target + "\"], \"limit\": 1}]";
        assertEquals("rules[0].targets[0]: " + message, error(json));
    }
}
