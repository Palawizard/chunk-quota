package fr.palawi.chunkquota.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;

import fr.palawi.chunkquota.core.alert.AlertMessages.RuleCount;
import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.config.JsonException;
import fr.palawi.chunkquota.core.count.ChunkCounter;
import fr.palawi.chunkquota.core.count.ChunkKeys;
import fr.palawi.chunkquota.core.count.DimensionCounts;
import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.rules.GameFacts;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The hover of an alert with more than one rule over its limit in the chunk (ALR-01). */
class OverInChunkTest {
    private static final long CHUNK = ChunkKeys.pack(7, -22);

    private final RuleSet rules = rules();
    private final List<Incident> opened = new ArrayList<>();
    private final GameFacts.Facts facts = new GameFacts.Facts();
    private final ChunkCounter<GameFacts.Type, GameFacts.Type> counter = new ChunkCounter<>(
            rules,
            rules.matcher(RuleKind.BLOCKS, facts),
            rules.matcher(RuleKind.ENTITIES, facts),
            new IncidentRegistry(rules, 200, 1200),
            List.of(),
            opened::add);

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [
                              {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 2},
                              {"name": "cows", "kind": "entities", "targets": ["minecraft:cow"], "limit": 2},
                              {"name": "block-entities", "kind": "blocks", "targets": ["block_entities"], "limit": 3},
                              {"name": "nether-hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 1, "dimensions": ["minecraft:the_nether"]}
                            ]
                            """), "rules");
        } catch (JsonException e) {
            throw new IllegalStateException(e);
        }
    }

    private Incident openedFor(String rule) {
        return opened.stream()
                .filter(incident -> incident.ruleName().equals(rule))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void listsEveryRuleOverItsLimitInTheChunk() {
        DimensionCounts<GameFacts.Type, GameFacts.Type> overworld = counter.dimension("minecraft:overworld");
        overworld.chunkLoaded(CHUNK, new int[] {5, 0, 6, 5}, 0);
        List<RuleCount> expected = List.of(new RuleCount("hoppers", 5, 2), new RuleCount("block-entities", 6, 3));
        assertEquals(expected, AlertMessages.overInChunk(openedFor("hoppers"), rules, overworld));
        assertEquals(expected, AlertMessages.overInChunk(openedFor("block-entities"), rules, overworld));
    }

    @Test
    void leavesOutTheRulesOfOtherDimensions() {
        DimensionCounts<GameFacts.Type, GameFacts.Type> nether = counter.dimension("minecraft:the_nether");
        nether.chunkLoaded(CHUNK, new int[] {1, 0, 2, 3}, 0);
        assertEquals(
                List.of(new RuleCount("nether-hoppers", 3, 1)),
                AlertMessages.overInChunk(openedFor("nether-hoppers"), rules, nether));
    }

    @Test
    void showsTheLineInTheHover() {
        DimensionCounts<GameFacts.Type, GameFacts.Type> overworld = counter.dimension("minecraft:overworld");
        overworld.chunkLoaded(CHUNK, new int[] {5, 0, 6, 5}, 0);
        Incident hoppers = openedFor("hoppers");
        assertEquals(
                "Chunk 7 -22\nOver the limit: hoppers 5/2, block-entities 6/3\nActions: none",
                AlertMessages.incident(hoppers, AlertMessages.overInChunk(hoppers, rules, overworld))
                        .parts()
                        .get(1)
                        .hover());
    }
}
