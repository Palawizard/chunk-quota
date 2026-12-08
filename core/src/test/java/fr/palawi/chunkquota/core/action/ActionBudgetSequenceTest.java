package fr.palawi.chunkquota.core.action;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Random sequences of passes and removals: no window of a minute grants more than the cap. */
class ActionBudgetSequenceTest {
    private static final int MINUTE_TICKS = 1200;

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 7, 42})
    void neverGoesOverACap(long seed) {
        Random random = new Random(seed);
        int entitiesPerPass = random.nextInt(60);
        int blocksPerPass = random.nextInt(20);
        int perMinute = random.nextInt(40);
        ActionBudget budget = new ActionBudget(entitiesPerPass, blocksPerPass, perMinute);
        List<long[]> granted = new ArrayList<>();
        int entitiesThisPass = 0;
        int blocksThisPass = 0;
        long tick = 0;
        for (int step = 0; step < 3000; step++) {
            tick += random.nextInt(200);
            int op = random.nextInt(5);
            if (op == 0) {
                budget.startPass();
                entitiesThisPass = 0;
                blocksThisPass = 0;
                continue;
            }
            int wanted = random.nextInt(30) - 2;
            int got;
            if (op < 3) {
                got = budget.takeEntities(tick, wanted);
                entitiesThisPass += got;
                assertTrue(entitiesThisPass <= entitiesPerPass, "entities per pass at step " + step);
            } else {
                got = budget.takeBlocks(tick, wanted);
                blocksThisPass += got;
                assertTrue(blocksThisPass <= blocksPerPass, "blocks per pass at step " + step);
            }
            assertTrue(got >= 0 && got <= Math.max(0, wanted), "granted " + got + " of " + wanted);
            granted.add(new long[] {tick, got});
            long windowStart = tick - MINUTE_TICKS + 1;
            long inWindow = granted.stream()
                    .filter(g -> g[0] >= windowStart)
                    .mapToLong(g -> g[1])
                    .sum();
            assertTrue(inWindow <= perMinute, inWindow + " actions in a minute at step " + step);
        }
    }
}
