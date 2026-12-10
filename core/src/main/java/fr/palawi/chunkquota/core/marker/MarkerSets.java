package fr.palawi.chunkquota.core.marker;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The marker set each player sees (CMD-04): the entity ids sent to that player and the tick the set
 * ends at. A new set replaces the previous one; the caller removes the ids handed back from the
 * player's client.
 *
 * @param <P> the player key
 */
public final class MarkerSets<P> {
    private static final int[] NONE = new int[0];

    private record Set(int[] ids, long endTick) {}

    private final Map<P, Set> sets = new HashMap<>();

    /** Keeps {@code ids} for the player until {@code endTick}; the ids of the previous set, or none. */
    public int[] replace(P player, int[] ids, long endTick) {
        Set previous = sets.put(player, new Set(ids.clone(), endTick));
        return previous == null ? NONE : previous.ids();
    }

    /** Drops the player's set ({@code show off}); its ids, or none when there was no set. */
    public int[] remove(P player) {
        Set previous = sets.remove(player);
        return previous == null ? NONE : previous.ids();
    }

    /** Drops every set that ends at or before {@code tick}, handing each player and its ids. */
    public void expire(long tick, BiConsumer<P, int[]> removed) {
        Iterator<Map.Entry<P, Set>> entries = sets.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<P, Set> entry = entries.next();
            if (entry.getValue().endTick() <= tick) {
                entries.remove();
                removed.accept(entry.getKey(), entry.getValue().ids());
            }
        }
    }

    public boolean isEmpty() {
        return sets.isEmpty();
    }
}
