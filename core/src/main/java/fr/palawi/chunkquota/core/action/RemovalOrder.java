package fr.palawi.chunkquota.core.action;

import fr.palawi.chunkquota.core.incident.Position;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Which blocks or entities of a chunk over a rule's limit are removed (REM-01, REM-02). The order
 * is fixed, so passes agree with each other and the result does not depend on load order: the
 * targets are sorted, the first {@code limit} stay and the rest go, at most {@code max} of them.
 */
public final class RemovalOrder {
    /** Highest y first, then x, then z. */
    public static final Comparator<Position> BLOCKS = Comparator.comparingInt(Position::y)
            .reversed()
            .thenComparingInt(Position::x)
            .thenComparingInt(Position::z);

    private RemovalOrder() {}

    /**
     * The entities to remove, in removal order: those after the first {@code limit} by UUID.
     *
     * @param counted the counted entities of the rule in the chunk (exempt ones left out)
     */
    public static <T> List<T> entities(List<T> counted, Function<T, UUID> uuid, int limit, int max) {
        return excess(counted, Comparator.comparing(uuid), limit, max);
    }

    /** The block positions to remove, in removal order. */
    public static List<Position> blocks(List<Position> counted, int limit, int max) {
        return excess(counted, BLOCKS, limit, max);
    }

    private static <T> List<T> excess(List<T> counted, Comparator<? super T> order, int limit, int max) {
        if (counted.size() <= limit || max <= 0) {
            return List.of();
        }
        List<T> sorted = new ArrayList<>(counted);
        sorted.sort(order);
        return List.copyOf(sorted.subList(limit, Math.min(sorted.size(), limit + max)));
    }
}
