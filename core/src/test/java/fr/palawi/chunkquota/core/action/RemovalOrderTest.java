package fr.palawi.chunkquota.core.action;

import static org.junit.jupiter.api.Assertions.assertEquals;

import fr.palawi.chunkquota.core.incident.Position;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class RemovalOrderTest {
    @Test
    void ordersEntitiesByUuidWhateverTheLoadOrder() {
        List<UUID> cows = new ArrayList<>();
        Random random = new Random(42);
        for (int i = 0; i < 40; i++) {
            cows.add(new UUID(random.nextLong(), random.nextLong()));
        }
        List<UUID> sorted = new ArrayList<>(cows);
        Collections.sort(sorted);
        assertEquals(sorted, RemovalOrder.entities(cows, Function.identity()));
        Collections.shuffle(cows, random);
        assertEquals(sorted, RemovalOrder.entities(cows, Function.identity()));
    }

    @Test
    void leavesTheCountedListAsItIs() {
        List<UUID> cows = new ArrayList<>(List.of(new UUID(0, 2), new UUID(0, 1)));
        RemovalOrder.entities(cows, Function.identity());
        assertEquals(List.of(new UUID(0, 2), new UUID(0, 1)), cows);
    }

    @Test
    void ordersBlocksFromTheTop() {
        // 40 hoppers in a column of 10 levels, 4 per level.
        List<Position> hoppers = new ArrayList<>();
        for (int y = 60; y < 70; y++) {
            for (int x = 0; x < 2; x++) {
                for (int z = 0; z < 2; z++) {
                    hoppers.add(new Position(x, y, z));
                }
            }
        }
        Collections.shuffle(hoppers, new Random(7));
        assertEquals(
                List.of(
                        new Position(0, 69, 0),
                        new Position(0, 69, 1),
                        new Position(1, 69, 0),
                        new Position(1, 69, 1),
                        new Position(0, 68, 0),
                        new Position(0, 68, 1),
                        new Position(1, 68, 0),
                        new Position(1, 68, 1)),
                RemovalOrder.blocks(hoppers).subList(0, 8));
    }

    @Test
    void ordersBlocksByHeightThenXThenZ() {
        List<Position> blocks = List.of(
                new Position(5, 64, 0),
                new Position(-3, 64, 9),
                new Position(-3, 64, 2),
                new Position(0, 70, 0),
                new Position(9, 10, 9));
        assertEquals(
                List.of(
                        new Position(0, 70, 0),
                        new Position(-3, 64, 2),
                        new Position(-3, 64, 9),
                        new Position(5, 64, 0),
                        new Position(9, 10, 9)),
                RemovalOrder.blocks(blocks));
    }
}
