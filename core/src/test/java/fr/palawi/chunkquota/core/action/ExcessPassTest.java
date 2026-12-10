package fr.palawi.chunkquota.core.action;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class ExcessPassTest {
    /** A chunk's counted targets: removing one takes it out of the count. */
    private static final class Chunk {
        final Set<Integer> present = new HashSet<>();
        final List<Integer> removed = new ArrayList<>();

        Chunk(int size) {
            for (int i = 0; i < size; i++) {
                present.add(i);
            }
        }

        List<Integer> ordered() {
            List<Integer> ordered = new ArrayList<>(present);
            ordered.sort(null);
            return ordered;
        }

        boolean remove(int target) {
            present.remove(target);
            removed.add(target);
            return true;
        }
    }

    @Test
    void removesTheExcessFromTheFront() {
        Chunk cows = new Chunk(40);
        ExcessPass.Result result = ExcessPass.run(
                cows.ordered(), 30, cows.present::size, () -> true, cows.present::contains, cows::remove);
        assertEquals(new ExcessPass.Result(10, 0, false), result);
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), cows.removed);
    }

    @Test
    void removesNothingAtTheLimit() {
        Chunk cows = new Chunk(30);
        ExcessPass.Result result = ExcessPass.run(
                cows.ordered(), 30, cows.present::size, () -> true, cows.present::contains, cows::remove);
        assertEquals(new ExcessPass.Result(0, 0, false), result);
    }

    @Test
    void stopsWhenTheBudgetRunsOut() {
        Chunk cows = new Chunk(100);
        ActionBudget budget = new ActionBudget(50, 16, 1000);
        ExcessPass.Result result = ExcessPass.run(
                cows.ordered(),
                30,
                cows.present::size,
                () -> budget.takeEntities(0, 1) == 1,
                cows.present::contains,
                cows::remove);
        assertEquals(new ExcessPass.Result(50, 20, true), result);
        assertEquals(0, cows.removed.get(0));
        assertEquals(49, cows.removed.get(49));
    }

    @Test
    void takesNoBudgetForATargetPassedOver() {
        Chunk cows = new Chunk(4);
        int[] taken = {0};
        ExcessPass.Result result = ExcessPass.run(
                cows.ordered(), 2, cows.present::size, () -> ++taken[0] <= 2, target -> target != 0, cows::remove);
        assertEquals(new ExcessPass.Result(2, 0, false), result);
        assertEquals(List.of(1, 2), cows.removed);
        assertEquals(2, taken[0]);
    }

    @Test
    void saysHowFarTheCountStaysOverWhenTargetsAreNeverRemoved() {
        // A wither and two cows under a limit of 0 on all mobs: the cows go, the wither stays.
        List<String> mobs = new ArrayList<>(List.of("cow-a", "wither", "cow-b"));
        List<String> removed = new ArrayList<>();
        ExcessPass.Result result =
                ExcessPass.run(List.copyOf(mobs), 0, mobs::size, () -> true, mob -> !mob.equals("wither"), mob -> {
                    mobs.remove(mob);
                    return removed.add(mob);
                });
        assertEquals(new ExcessPass.Result(2, 1, false), result);
        assertEquals(List.of("cow-a", "cow-b"), removed);
    }

    @Test
    void readsTheCountAgainAfterARemovalThatTakesTwo() {
        // Two doors (two halves each) over a limit of 2: breaking the top half of the first door
        // breaks its bottom half too, so the second door stays.
        List<String> halves = new ArrayList<>(List.of("door1-top", "door1-bottom", "door2-top", "door2-bottom"));
        ExcessPass.Result result =
                ExcessPass.run(List.copyOf(halves), 2, halves::size, () -> true, halves::contains, half -> {
                    String door = half.substring(0, 5);
                    return halves.removeIf(other -> other.startsWith(door));
                });
        assertEquals(new ExcessPass.Result(1, 0, false), result);
        assertEquals(List.of("door2-top", "door2-bottom"), halves);
    }

    @Test
    void countsNoRemovalForATargetThatStays() {
        // A water source under a block rule: breaking it puts the same state back.
        Chunk blocks = new Chunk(4);
        int[] taken = {0};
        ExcessPass.Result result = ExcessPass.run(
                blocks.ordered(),
                2,
                blocks.present::size,
                () -> ++taken[0] <= 10,
                blocks.present::contains,
                target -> target != 0 && blocks.remove(target));
        assertEquals(new ExcessPass.Result(2, 0, false), result);
        assertEquals(List.of(1, 2), blocks.removed);
        assertEquals(3, taken[0]);
    }

    @Test
    void worksOnEntitiesInRemovalOrder() {
        List<UUID> present = new ArrayList<>();
        for (int i = 9; i >= 0; i--) {
            present.add(new UUID(0, i));
        }
        List<UUID> ordered = RemovalOrder.entities(present, Function.identity());
        ExcessPass.Result result =
                ExcessPass.run(ordered, 7, present::size, () -> true, present::contains, present::remove);
        assertEquals(new ExcessPass.Result(3, 0, false), result);
        assertEquals(
                List.of(
                        new UUID(0, 9),
                        new UUID(0, 8),
                        new UUID(0, 7),
                        new UUID(0, 6),
                        new UUID(0, 5),
                        new UUID(0, 4),
                        new UUID(0, 3)),
                present);
    }
}
