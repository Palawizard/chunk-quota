package fr.palawi.chunkquota.core.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import fr.palawi.chunkquota.core.count.ChunkKeys;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RefusalLogTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final int COOLDOWN = 6000;

    private final RefusalLog log = new RefusalLog(COOLDOWN);
    private final List<RefusalLog.Line> lines = new ArrayList<>();

    @Test
    void theFirstRefusalIsWrittenAtOnce() {
        log.refused(OVERWORLD, 7L, "cows", 100, lines::add);
        assertEquals(List.of(new RefusalLog.Line(OVERWORLD, 7L, "cows", 1)), lines);
    }

    @Test
    void theNextOnesAreFoldedUntilTheCooldownEnds() {
        log.refused(OVERWORLD, 7L, "cows", 100, lines::add);
        for (int i = 0; i < 30; i++) {
            log.refused(OVERWORLD, 7L, "cows", 200 + i, lines::add);
        }
        log.tick(100 + COOLDOWN - 1, lines::add);
        assertEquals(1, lines.size());
        log.tick(100 + COOLDOWN, lines::add);
        assertEquals(new RefusalLog.Line(OVERWORLD, 7L, "cows", 30), lines.get(1));
    }

    @Test
    void aFoldedLineStartsANewCooldown() {
        log.refused(OVERWORLD, 7L, "cows", 0, lines::add);
        log.refused(OVERWORLD, 7L, "cows", 10, lines::add);
        log.tick(COOLDOWN, lines::add);
        log.refused(OVERWORLD, 7L, "cows", COOLDOWN + 1, lines::add);
        log.tick(2 * COOLDOWN - 1, lines::add);
        assertEquals(2, lines.size());
        log.tick(2 * COOLDOWN, lines::add);
        assertEquals(new RefusalLog.Line(OVERWORLD, 7L, "cows", 1), lines.get(2));
    }

    @Test
    void aChunkWithNoRefusalDuringItsCooldownIsWrittenAtOnceAfterIt() {
        log.refused(OVERWORLD, 7L, "cows", 0, lines::add);
        log.tick(COOLDOWN, lines::add);
        log.refused(OVERWORLD, 7L, "cows", COOLDOWN + 5, lines::add);
        assertEquals(
                List.of(new RefusalLog.Line(OVERWORLD, 7L, "cows", 1), new RefusalLog.Line(OVERWORLD, 7L, "cows", 1)),
                lines);
    }

    @Test
    void chunksRulesAndDimensionsFoldApart() {
        log.refused(OVERWORLD, 7L, "cows", 0, lines::add);
        log.refused(OVERWORLD, 8L, "cows", 0, lines::add);
        log.refused(OVERWORLD, 7L, "hoppers", 0, lines::add);
        log.refused("minecraft:the_nether", 7L, "cows", 0, lines::add);
        assertEquals(4, lines.size());
    }

    @Test
    void flushWritesTheFoldedRefusalsAndForgetsEveryChunk() {
        log.refused(OVERWORLD, 7L, "cows", 0, lines::add);
        log.refused(OVERWORLD, 7L, "cows", 1, lines::add);
        log.refused(OVERWORLD, 8L, "cows", 1, lines::add);
        log.flush(lines::add);
        assertEquals(new RefusalLog.Line(OVERWORLD, 7L, "cows", 1), lines.get(2));
        assertEquals(3, lines.size());
        log.refused(OVERWORLD, 8L, "cows", 2, lines::add);
        assertEquals(4, lines.size(), "written at once after a flush");
    }

    @Test
    void aLineNamesTheRuleAndTheChunk() {
        assertEquals(
                "Refused 3 cows in minecraft:overworld, chunk 255 -2",
                new RefusalLog.Line(OVERWORLD, ChunkKeys.pack(255, -2), "cows", 3).text());
    }

    @Test
    void aNegativeCooldownIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new RefusalLog(-1));
    }
}
