package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChunkTalliesTest {
    private static final long HOME = ChunkKeys.pack(0, 0);
    private static final long EAST = ChunkKeys.pack(1, 0);

    private final ChunkTallies tallies = new ChunkTallies(3);

    @Test
    void countsEachRuleOfATarget() {
        int[] cowRules = {0, 2};
        for (int i = 0; i < 30; i++) {
            tallies.add(HOME, cowRules, 1);
        }
        assertEquals(30, tallies.count(HOME, 0));
        assertEquals(0, tallies.count(HOME, 1));
        assertEquals(30, tallies.count(HOME, 2));
        assertEquals(0, tallies.count(EAST, 0));
    }

    @Test
    void movesCountsBetweenChunks() {
        int[] rules = {1};
        for (int i = 0; i < 30; i++) {
            tallies.add(HOME, rules, 1);
        }
        for (int i = 0; i < 15; i++) {
            tallies.add(HOME, rules, -1);
            tallies.add(EAST, rules, 1);
        }
        assertEquals(15, tallies.count(HOME, 1));
        assertEquals(15, tallies.count(EAST, 1));
    }

    @Test
    void dropsAChunkWhenItsLastCountGoes() {
        tallies.add(HOME, new int[] {0, 1}, 2);
        tallies.add(HOME, new int[] {0}, -2);
        assertTrue(tallies.chunks().contains(HOME));
        tallies.add(HOME, new int[] {1}, -2);
        assertFalse(tallies.chunks().contains(HOME));
    }

    @Test
    void neverGoesBelowZero() {
        tallies.add(HOME, new int[] {0}, -1);
        assertTrue(tallies.chunks().isEmpty());
        tallies.add(HOME, new int[] {0, 1}, 1);
        tallies.add(HOME, new int[] {0}, -5);
        assertEquals(0, tallies.count(HOME, 0));
        assertEquals(1, tallies.count(HOME, 1));
        tallies.add(HOME, new int[] {1}, -1);
        assertTrue(tallies.chunks().isEmpty());
    }

    @Test
    void ignoresTargetsWithoutRules() {
        tallies.add(HOME, new int[0], 1);
        assertTrue(tallies.chunks().isEmpty());
    }

    @Test
    void setReportsDrift() {
        assertFalse(tallies.set(HOME, new int[] {0, 0, 0}));
        assertTrue(tallies.set(HOME, new int[] {40, 0, 3}));
        assertFalse(tallies.set(HOME, new int[] {40, 0, 3}));
        tallies.add(HOME, new int[] {0}, -10);
        assertTrue(tallies.set(HOME, new int[] {40, 0, 3}));
        assertEquals(40, tallies.count(HOME, 0));
        assertTrue(tallies.set(HOME, new int[] {0, 0, 0}));
        assertTrue(tallies.chunks().isEmpty());
    }

    @Test
    void keepsTheTotalAfterSet() {
        tallies.set(HOME, new int[] {2, 0, 1});
        tallies.add(HOME, new int[] {0}, -2);
        tallies.add(HOME, new int[] {2}, -1);
        assertTrue(tallies.chunks().isEmpty());
    }

    @Test
    void refusesWrongCounts() {
        assertThrows(IllegalArgumentException.class, () -> tallies.set(HOME, new int[] {1, 2}));
        assertThrows(IllegalArgumentException.class, () -> tallies.set(HOME, new int[] {1, -2, 0}));
    }

    @Test
    void forgetsAnUnloadedChunk() {
        tallies.set(HOME, new int[] {30, 0, 0});
        tallies.drop(HOME);
        assertEquals(0, tallies.count(HOME, 0));
        assertTrue(tallies.chunks().isEmpty());
    }

    @Test
    void remappedMovesTheKeptCountsAndDropsTheOthers() {
        tallies.add(HOME, new int[] {0, 1, 2}, 4);
        tallies.add(EAST, new int[] {1}, 2);
        ChunkTallies next = tallies.remapped(new int[] {1, -1, 0}, 2);
        assertEquals(4, next.count(HOME, 0));
        assertEquals(4, next.count(HOME, 1));
        assertFalse(next.chunks().contains(EAST));
        assertThrows(IllegalArgumentException.class, () -> tallies.remapped(new int[] {0}, 2));
    }

    @Test
    void givesTheChunksWithACountOfARule() {
        tallies.add(HOME, new int[] {0}, 3);
        tallies.add(EAST, new int[] {1}, 2);
        java.util.Map<Long, Integer> seen = new java.util.HashMap<>();
        tallies.forEachCount(0, seen::put);
        assertEquals(java.util.Map.of(HOME, 3), seen);
    }
}
