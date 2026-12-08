package fr.palawi.chunkquota.core.count;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The loaded chunks with the highest count to limit ratio (CMD-02), for one rule or all: with
 * every rule, a chunk is listed once, for its highest ratio. A limit of 0 ranks above any other.
 */
public final class TopChunks {
    public static final int SIZE = 10;

    /** One chunk's count of one rule. */
    public record Entry(String dimension, long chunk, int rule, int count, int limit) {}

    private static final Comparator<Entry> HIGHEST_RATIO_FIRST = (a, b) -> {
        int byRatio = Long.compare((long) b.count() * a.limit(), (long) a.count() * b.limit());
        return byRatio != 0 ? byRatio : Integer.compare(b.count(), a.count());
    };

    private record Key(String dimension, long chunk) {}

    private final Map<Key, Entry> best = new HashMap<>();

    /** Takes one count above zero. */
    public void offer(String dimension, long chunk, int rule, int count, int limit) {
        Entry entry = new Entry(dimension, chunk, rule, count, limit);
        best.merge(
                new Key(dimension, chunk), entry, (old, now) -> HIGHEST_RATIO_FIRST.compare(now, old) < 0 ? now : old);
    }

    /** At most {@link #SIZE} chunks, highest ratio first, then highest count. */
    public List<Entry> top() {
        List<Entry> all = new ArrayList<>(best.values());
        all.sort(HIGHEST_RATIO_FIRST);
        return List.copyOf(all.subList(0, Math.min(SIZE, all.size())));
    }
}
