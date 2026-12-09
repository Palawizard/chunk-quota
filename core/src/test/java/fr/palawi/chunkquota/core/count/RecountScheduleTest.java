package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecountScheduleTest {
    private final List<String> loaded = new ArrayList<>(List.of("a", "b", "c", "d", "e"));
    private final List<String> recounted = new ArrayList<>();
    private int snapshots;

    private void tick(RecountSchedule<String> schedule, int ticks) {
        for (int i = 0; i < ticks; i++) {
            schedule.tick(
                    () -> {
                        snapshots++;
                        return loaded;
                    },
                    recounted::add);
        }
    }

    @Test
    void startsAfterTheIntervalAndCapsEachTick() {
        RecountSchedule<String> schedule = new RecountSchedule<>(3, 2);
        tick(schedule, 2);
        assertEquals(List.of(), recounted);
        tick(schedule, 1);
        assertEquals(List.of("a", "b"), recounted);
        assertTrue(schedule.running());
        tick(schedule, 1);
        assertEquals(List.of("a", "b", "c", "d"), recounted);
        tick(schedule, 1);
        assertEquals(List.of("a", "b", "c", "d", "e"), recounted);
        assertFalse(schedule.running());
        assertEquals(1, snapshots);
    }

    @Test
    void repeatsEveryIntervalFromTheStartOfAPass() {
        RecountSchedule<String> schedule = new RecountSchedule<>(3, 5);
        tick(schedule, 3);
        assertEquals(5, recounted.size());
        tick(schedule, 2);
        assertEquals(5, recounted.size());
        tick(schedule, 1);
        assertEquals(10, recounted.size());
        assertEquals(2, snapshots);
    }

    @Test
    void waitsForALongPassToEnd() {
        RecountSchedule<String> schedule = new RecountSchedule<>(2, 1);
        tick(schedule, 6);
        assertEquals(List.of("a", "b", "c", "d", "e"), recounted);
        assertEquals(1, snapshots);
        tick(schedule, 1);
        assertEquals(2, snapshots);
        assertEquals("a", recounted.get(5));
    }

    @Test
    void worksOnTheChunksLoadedAtTheStart() {
        RecountSchedule<String> schedule = new RecountSchedule<>(1, 2);
        tick(schedule, 1);
        loaded.add("f");
        loaded.remove("e");
        tick(schedule, 2);
        assertEquals(List.of("a", "b", "c", "d", "e"), recounted);
    }

    @Test
    void handlesNoLoadedChunk() {
        loaded.clear();
        RecountSchedule<String> schedule = new RecountSchedule<>(2, 4);
        tick(schedule, 4);
        assertEquals(2, snapshots);
        assertFalse(schedule.running());
    }

    @Test
    void refusesAZeroSetting() {
        assertThrows(IllegalArgumentException.class, () -> new RecountSchedule<String>(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new RecountSchedule<String>(1, 0));
    }

    @Test
    void tellsWhenAPassEnds() {
        RecountSchedule<String> schedule = new RecountSchedule<>(2, 3);
        List<Boolean> ended = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ended.add(schedule.tick(() -> loaded, recounted::add));
        }
        assertEquals(List.of(false, false, true, false), ended);
    }

    @Test
    void anEmptyPassEndsInTheTickItStarts() {
        RecountSchedule<String> schedule = new RecountSchedule<>(1, 3);
        assertTrue(schedule.tick(List::<String>of, recounted::add));
        assertFalse(schedule.running());
    }

    @Test
    void aPassAskedSoonStartsAtTheNextTick() {
        RecountSchedule<String> schedule = new RecountSchedule<>(100, 10);
        schedule.passSoon();
        tick(schedule, 1);
        assertEquals(loaded, recounted);
        tick(schedule, 99);
        assertEquals(5, recounted.size());
        tick(schedule, 1);
        assertEquals(10, recounted.size());
    }
}
