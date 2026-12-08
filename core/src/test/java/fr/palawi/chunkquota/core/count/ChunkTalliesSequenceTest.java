package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Random sequences of adds, sets and drops checked against a plain map of counts. */
class ChunkTalliesSequenceTest {
    private static final int RULES = 4;
    private static final long[] CHUNKS = {
        ChunkKeys.pack(0, 0), ChunkKeys.pack(1, 0), ChunkKeys.pack(-1, 5), ChunkKeys.pack(251, 251)
    };

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 7, 42})
    void matchesAPlainMapOfCounts(long seed) {
        Random random = new Random(seed);
        ChunkTallies tallies = new ChunkTallies(RULES);
        Map<Long, int[]> model = new HashMap<>();
        for (int step = 0; step < 5000; step++) {
            long chunk = CHUNKS[random.nextInt(CHUNKS.length)];
            int[] counts = model.computeIfAbsent(chunk, c -> new int[RULES]);
            int op = random.nextInt(10);
            if (op < 7) {
                int[] rules = IntStream.range(0, RULES)
                        .filter(r -> random.nextBoolean())
                        .toArray();
                int delta = random.nextInt(7) - 3;
                tallies.add(chunk, rules, delta);
                for (int rule : rules) {
                    counts[rule] = Math.max(0, counts[rule] + delta);
                }
            } else if (op < 9) {
                int[] next =
                        IntStream.range(0, RULES).map(r -> random.nextInt(3)).toArray();
                boolean changed = !Arrays.equals(counts, next);
                assertEquals(changed, tallies.set(chunk, next), "step " + step);
                System.arraycopy(next, 0, counts, 0, RULES);
            } else {
                tallies.drop(chunk);
                Arrays.fill(counts, 0);
            }
            Set<Long> nonEmpty = new HashSet<>();
            for (long c : CHUNKS) {
                int[] expected = model.getOrDefault(c, new int[RULES]);
                for (int rule = 0; rule < RULES; rule++) {
                    assertEquals(expected[rule], tallies.count(c, rule), "step " + step);
                }
                if (IntStream.of(expected).sum() > 0) {
                    nonEmpty.add(c);
                }
            }
            assertEquals(nonEmpty, new HashSet<>(tallies.chunks()), "step " + step);
        }
    }
}
