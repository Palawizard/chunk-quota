package fr.palawi.chunkquota.core.count;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Arrays;

/**
 * Counts per chunk and rule for one dimension and one kind (blocks or entities), keyed by packed
 * chunk longs. Each chunk has an array of one count per rule plus their total; a chunk whose total
 * falls to zero is dropped, so memory follows the chunks that hold something counted. Updates are
 * constant time and allocate nothing once a chunk has an array. Server thread only.
 */
public final class ChunkTallies {
    /** Told of one chunk's count of a rule. */
    @FunctionalInterface
    public interface ChunkCount {
        void accept(long chunk, int count);
    }

    private final int rules;
    private final Long2ObjectOpenHashMap<int[]> chunks = new Long2ObjectOpenHashMap<>();

    /** @param rules the number of rules in the rule set; counts are indexed by rule index */
    public ChunkTallies(int rules) {
        this.rules = rules;
    }

    /**
     * Adds {@code delta} to the count of each rule in {@code ruleIndexes}. A count never goes
     * below zero: a removal the tallies never saw added is left for the next recount to fix.
     */
    public void add(long chunk, int[] ruleIndexes, int delta) {
        if (ruleIndexes.length == 0 || delta == 0) {
            return;
        }
        int[] counts = chunks.get(chunk);
        if (counts == null) {
            if (delta < 0) {
                return;
            }
            counts = new int[rules + 1];
            chunks.put(chunk, counts);
        }
        for (int rule : ruleIndexes) {
            int next = Math.max(0, counts[rule] + delta);
            counts[rules] += next - counts[rule];
            counts[rule] = next;
        }
        if (counts[rules] == 0) {
            chunks.remove(chunk);
        }
    }

    /** Gives every chunk whose count of {@code rule} is above zero. */
    public void forEachCount(int rule, ChunkCount consumer) {
        for (Long2ObjectMap.Entry<int[]> entry : chunks.long2ObjectEntrySet()) {
            int count = entry.getValue()[rule];
            if (count > 0) {
                consumer.accept(entry.getLongKey(), count);
            }
        }
    }

    public int count(long chunk, int rule) {
        int[] counts = chunks.get(chunk);
        return counts == null ? 0 : counts[rule];
    }

    /**
     * Replaces the counts of a chunk, when it loads or is recounted.
     *
     * @param counts one count per rule
     * @return whether any count changed (drift, for a recount)
     */
    public boolean set(long chunk, int[] counts) {
        if (counts.length != rules) {
            throw new IllegalArgumentException("expected " + rules + " counts, got " + counts.length);
        }
        int total = 0;
        for (int count : counts) {
            if (count < 0) {
                throw new IllegalArgumentException("negative count " + count);
            }
            total += count;
        }
        int[] old = chunks.get(chunk);
        boolean changed = old == null ? total > 0 : !Arrays.equals(old, 0, rules, counts, 0, rules);
        if (total == 0) {
            chunks.remove(chunk);
        } else {
            int[] stored = Arrays.copyOf(counts, rules + 1);
            stored[rules] = total;
            chunks.put(chunk, stored);
        }
        return changed;
    }

    /**
     * The tallies for a reloaded rule set: the count of old rule {@code i} becomes the count of
     * new rule {@code newIndexOfOld[i]}, and is dropped when that is -1.
     */
    public ChunkTallies remapped(int[] newIndexOfOld, int newRules) {
        if (newIndexOfOld.length != rules) {
            throw new IllegalArgumentException("expected " + rules + " indexes, got " + newIndexOfOld.length);
        }
        ChunkTallies next = new ChunkTallies(newRules);
        int[] counts = new int[newRules];
        for (Long2ObjectMap.Entry<int[]> entry : chunks.long2ObjectEntrySet()) {
            Arrays.fill(counts, 0);
            for (int old = 0; old < rules; old++) {
                if (newIndexOfOld[old] >= 0) {
                    counts[newIndexOfOld[old]] = entry.getValue()[old];
                }
            }
            next.set(entry.getLongKey(), counts);
        }
        return next;
    }

    /** Forgets a chunk, when it unloads. */
    public void drop(long chunk) {
        chunks.remove(chunk);
    }

    /** The chunks with at least one counted block or entity; a live view, not to be changed. */
    public LongSet chunks() {
        return chunks.keySet();
    }

    public int rules() {
        return rules;
    }
}
