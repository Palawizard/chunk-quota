package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class TopChunksTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    void ranksByRatioThenCount() {
        TopChunks top = new TopChunks();
        top.offer(OVERWORLD, ChunkKeys.pack(0, 0), 0, 30, 48);
        top.offer(OVERWORLD, ChunkKeys.pack(1, 0), 0, 52, 48);
        top.offer(NETHER, ChunkKeys.pack(1, 0), 0, 27, 24);
        top.offer(OVERWORLD, ChunkKeys.pack(2, 0), 0, 50, 96);
        assertEquals(
                List.of(
                        new TopChunks.Entry(NETHER, ChunkKeys.pack(1, 0), 0, 27, 24),
                        new TopChunks.Entry(OVERWORLD, ChunkKeys.pack(1, 0), 0, 52, 48),
                        new TopChunks.Entry(OVERWORLD, ChunkKeys.pack(0, 0), 0, 30, 48),
                        new TopChunks.Entry(OVERWORLD, ChunkKeys.pack(2, 0), 0, 50, 96)),
                top.top());
    }

    @Test
    void breaksATieOfRatiosByTheHigherCount() {
        TopChunks top = new TopChunks();
        top.offer(OVERWORLD, ChunkKeys.pack(0, 0), 0, 26, 24);
        top.offer(OVERWORLD, ChunkKeys.pack(1, 0), 0, 52, 48);
        assertEquals(52, top.top().get(0).count());
    }

    @Test
    void listsAChunkOnceForItsHighestRatioAndALimitOfZeroFirst() {
        TopChunks top = new TopChunks();
        long chunk = ChunkKeys.pack(5, 5);
        top.offer(OVERWORLD, chunk, 0, 10, 48);
        top.offer(OVERWORLD, chunk, 1, 3, 2);
        top.offer(OVERWORLD, ChunkKeys.pack(6, 5), 2, 1, 0);
        assertEquals(
                List.of(
                        new TopChunks.Entry(OVERWORLD, ChunkKeys.pack(6, 5), 2, 1, 0),
                        new TopChunks.Entry(OVERWORLD, chunk, 1, 3, 2)),
                top.top());
    }

    @Test
    void keepsTenChunks() {
        TopChunks top = new TopChunks();
        for (int i = 0; i < 25; i++) {
            top.offer(OVERWORLD, ChunkKeys.pack(i, 0), 0, i + 1, 10);
        }
        List<TopChunks.Entry> ten = top.top();
        assertEquals(10, ten.size());
        assertEquals(25, ten.get(0).count());
        assertEquals(16, ten.get(9).count());
    }
}
