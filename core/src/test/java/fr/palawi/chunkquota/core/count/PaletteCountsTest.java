package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import fr.palawi.chunkquota.core.config.Json;
import fr.palawi.chunkquota.core.rules.GameFacts;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleMatcher;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Block counts of a real chunk: {@code chunk-251-251-1.21.1.json} holds the palette states and
 * counts of every section of overworld chunk 251 251 of a NeoForge 1.21.1 world (an ocean chunk
 * where the smoke test placed a dispenser, a redstone block and a shulker box).
 */
class PaletteCountsTest {
    private static final long CHUNK = ChunkKeys.pack(251, 251);

    private final RuleSet rules = rules();
    private final RuleMatcher<GameFacts.Type> matcher = rules.matcher(RuleKind.BLOCKS, new GameFacts.Facts());

    private static RuleSet rules() {
        try {
            return RuleSet.read(Json.parse("""
                            [
                              {"name": "ores", "kind": "blocks", "targets": ["#c:ores"], "limit": 100},
                              {"name": "block-entities", "kind": "blocks", "targets": ["block_entities"], "limit": 1024},
                              {"name": "stone", "kind": "blocks", "targets": ["minecraft:stone"], "limit": 5000},
                              {"name": "water", "kind": "blocks", "targets": ["minecraft:water"], "limit": 5000},
                              {"name": "shulkers", "kind": "blocks", "targets": ["#minecraft:shulker_boxes"], "limit": 2},
                              {"name": "hoppers", "kind": "blocks", "targets": ["minecraft:hopper"], "limit": 48}
                            ]
                            """), "rules");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<?> sections() throws Exception {
        try (InputStream in = PaletteCountsTest.class.getResourceAsStream("/chunk-251-251-1.21.1.json")) {
            Map<?, ?> root = (Map<?, ?>) Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            return (List<?>) root.get("sections");
        }
    }

    private int[] countChunk() throws Exception {
        PaletteCounts<GameFacts.Type> counts = new PaletteCounts<>(matcher, rules.size());
        for (Object section : sections()) {
            for (Object entry : (List<?>) ((Map<?, ?>) section).get("states")) {
                List<?> pair = (List<?>) entry;
                counts.accept(GameFacts.state((String) pair.get(0)), ((BigDecimal) pair.get(1)).intValueExact());
            }
        }
        return counts.counts();
    }

    @Test
    void sumsEveryRuleOverTheSections() throws Exception {
        // ores: 60 copper, 42 coal, 41 iron, 39 deepslate diamond, 34 deepslate redstone,
        // 34 deepslate iron, 32 deepslate gold, 15 deepslate lapis, 14 lapis, 3 deepslate copper,
        // 3 redstone; water: every level and the waterlogged sources of the ocean.
        assertArrayEquals(new int[] {317, 2, 8498, 2806, 1, 0}, countChunk());
    }

    @Test
    void followsBlockChangesAfterTheLoadCount() throws Exception {
        ChunkTallies tallies = new ChunkTallies(rules.size());
        tallies.set(CHUNK, countChunk());
        GameFacts.Type air = GameFacts.state("minecraft:air");
        GameFacts.Type hopper = GameFacts.state("minecraft:hopper[enabled=true,facing=down]");
        for (int i = 0; i < 40; i++) {
            tallies.add(CHUNK, matcher.rulesFor(air), -1);
            tallies.add(CHUNK, matcher.rulesFor(hopper), 1);
        }
        for (int i = 0; i < 10; i++) {
            tallies.add(CHUNK, matcher.rulesFor(hopper), -1);
            tallies.add(CHUNK, matcher.rulesFor(air), 1);
        }
        assertEquals(30, tallies.count(CHUNK, rules.indexOf("hoppers")));
        assertEquals(32, tallies.count(CHUNK, rules.indexOf("block-entities")));
        assertEquals(317, tallies.count(CHUNK, rules.indexOf("ores")));
        tallies.drop(CHUNK);
        tallies.set(CHUNK, countChunk());
        assertEquals(0, tallies.count(CHUNK, rules.indexOf("hoppers")));
    }
}
