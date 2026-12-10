package fr.palawi.chunkquota.core.marker;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MarkerSetsTest {
    private final MarkerSets<String> sets = new MarkerSets<>();

    private Map<String, int[]> expire(long tick) {
        Map<String, int[]> removed = new LinkedHashMap<>();
        sets.expire(tick, removed::put);
        return removed;
    }

    @Test
    void aNewSetHandsBackThePreviousIds() {
        assertArrayEquals(new int[0], sets.replace("staff", new int[] {1, 2}, 100));
        assertArrayEquals(new int[] {1, 2}, sets.replace("staff", new int[] {3}, 200));
        assertArrayEquals(new int[] {3}, sets.remove("staff"));
        assertTrue(sets.isEmpty());
    }

    @Test
    void showOffWithoutASetRemovesNothing() {
        assertArrayEquals(new int[0], sets.remove("staff"));
    }

    @Test
    void aSetEndsAtItsTickAndNotBefore() {
        sets.replace("staff", new int[] {1, 2}, 100);
        sets.replace("other", new int[] {3}, 150);
        assertTrue(expire(99).isEmpty());
        Map<String, int[]> removed = expire(100);
        assertEquals(1, removed.size());
        assertArrayEquals(new int[] {1, 2}, removed.get("staff"));
        assertFalse(sets.isEmpty());
        assertArrayEquals(new int[] {3}, expire(400).get("other"));
        assertTrue(sets.isEmpty());
    }

    @Test
    void aReplacedSetTakesTheNewEnd() {
        sets.replace("staff", new int[] {1}, 100);
        sets.replace("staff", new int[] {2}, 300);
        assertTrue(expire(200).isEmpty());
        assertArrayEquals(new int[] {2}, expire(300).get("staff"));
    }

    @Test
    void keepsItsOwnCopyOfTheIds() {
        int[] ids = {1, 2};
        sets.replace("staff", ids, 100);
        ids[0] = 9;
        assertArrayEquals(new int[] {1, 2}, sets.remove("staff"));
    }
}
