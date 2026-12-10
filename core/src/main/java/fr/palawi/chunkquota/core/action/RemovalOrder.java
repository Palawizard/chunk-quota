package fr.palawi.chunkquota.core.action;

import fr.palawi.chunkquota.core.incident.Position;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * The fixed order in which the blocks or entities of a chunk over a rule's limit are removed
 * (REM-01, REM-02) and marked (CMD-04), so passes agree with each other and the result does not
 * depend on load order. {@link ExcessPass} takes the excess from the front.
 */
public final class RemovalOrder {
    /** Highest y first, then x, then z. */
    public static final Comparator<Position> BLOCKS = Comparator.comparingInt(Position::y)
            .reversed()
            .thenComparingInt(Position::x)
            .thenComparingInt(Position::z);

    private RemovalOrder() {}

    /** The entities, lowest UUID first; a sorted copy. */
    public static <T> List<T> entities(List<T> counted, Function<T, UUID> uuid) {
        return sorted(counted, Comparator.comparing(uuid));
    }

    /** The block positions, from the top; a sorted copy. */
    public static List<Position> blocks(List<Position> counted) {
        return sorted(counted, BLOCKS);
    }

    private static <T> List<T> sorted(List<T> counted, Comparator<? super T> order) {
        List<T> sorted = new ArrayList<>(counted);
        sorted.sort(order);
        return sorted;
    }
}
