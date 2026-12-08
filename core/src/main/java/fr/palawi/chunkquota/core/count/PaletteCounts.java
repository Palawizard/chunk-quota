package fr.palawi.chunkquota.core.count;

import fr.palawi.chunkquota.core.rules.RuleMatcher;

/**
 * Turns the game's per-section palette count, a list of (block state, count) pairs, into one
 * count per rule for a whole chunk (CNT-01). The band feeds it every section that can hold a
 * target, then stores {@link #counts()} with {@link ChunkTallies#set}.
 *
 * @param <K> the band's block state class
 */
public final class PaletteCounts<K> {
    private final RuleMatcher<K> matcher;
    private final int[] counts;

    public PaletteCounts(RuleMatcher<K> matcher, int rules) {
        this.matcher = matcher;
        this.counts = new int[rules];
    }

    /** Adds the blocks of one palette entry to every rule its state matches. */
    public void accept(K state, int count) {
        for (int rule : matcher.rulesFor(state)) {
            counts[rule] += count;
        }
    }

    /** One count per rule; the array is this object's own. */
    public int[] counts() {
        return counts;
    }
}
