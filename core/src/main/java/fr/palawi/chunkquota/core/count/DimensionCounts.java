package fr.palawi.chunkquota.core.count;

import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.Position;
import fr.palawi.chunkquota.core.rules.Rule;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleSet;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Arrays;

/**
 * The block and entity counts of one dimension, and the incidents they open. Only the rules that
 * apply in the dimension count ({@link Rule#appliesIn}); an ignored dimension counts nothing.
 *
 * <p>Block counts exist for loaded chunks only: set when the chunk loads, followed on each block
 * change, dropped when it unloads. Entity counts follow adds, removals and chunk changes, which the
 * game also fires for entities whose chunk is not loaded yet (world generation adds them first).
 * Entities unload apart from their chunk: a chunk at the edge of the loaded area keeps its blocks
 * loaded and its entities saved. So an entity that unloads leaves the counts without telling the
 * incidents, which keep the count measured while the entities were there, and a chunk load gives
 * the incidents its block counts only. Server thread only.
 */
public final class DimensionCounts<B, E> {
    private static final int[] NONE = new int[0];

    private final ChunkCounter<B, E> counter;
    private final String id;
    private final boolean ignored;
    private final boolean everyRule;
    private final boolean[] applies;
    private final int[] blockRulesHere;
    private final int[] entityRulesHere;
    private final ChunkTallies blocks;
    private final ChunkTallies entities;
    private final LongOpenHashSet loaded;
    private final Reference2ObjectOpenHashMap<int[], int[]> narrowed = new Reference2ObjectOpenHashMap<>();
    private final int[] scratch;

    DimensionCounts(ChunkCounter<B, E> counter, String id, boolean ignored) {
        this(counter, id, ignored, null, null);
    }

    /**
     * The counts after a config reload: the loaded chunks of {@code previous}, and its block counts
     * of the rules kept that still apply here, moved to their new index ({@code newIndexOfOld}, -1
     * for a rule dropped). Entity counts start empty: the band counts every loaded entity again
     * with the new rules ({@link #entitiesCounted}).
     */
    DimensionCounts(
            ChunkCounter<B, E> counter,
            String id,
            boolean ignored,
            DimensionCounts<B, E> previous,
            int[] newIndexOfOld) {
        this.counter = counter;
        this.id = id;
        this.ignored = ignored;
        RuleSet rules = counter.rules;
        applies = new boolean[rules.size()];
        IntArrayList blockRules = new IntArrayList();
        IntArrayList entityRules = new IntArrayList();
        boolean every = true;
        for (int i = 0; i < rules.size(); i++) {
            Rule rule = rules.get(i);
            applies[i] = !ignored && rule.appliesIn(id);
            every &= applies[i];
            if (applies[i]) {
                (rule.kind() == RuleKind.BLOCKS ? blockRules : entityRules).add(i);
            }
        }
        everyRule = every;
        blockRulesHere = blockRules.toIntArray();
        entityRulesHere = entityRules.toIntArray();
        if (previous == null || ignored || previous.ignored) {
            blocks = new ChunkTallies(rules.size());
            entities = new ChunkTallies(rules.size());
        } else {
            int[] keptHere = new int[newIndexOfOld.length];
            for (int old = 0; old < keptHere.length; old++) {
                int index = newIndexOfOld[old];
                keptHere[old] = index >= 0 && applies[index] ? index : -1;
            }
            blocks = previous.blocks.remapped(keptHere, rules.size());
            entities = new ChunkTallies(rules.size());
        }
        loaded = previous == null ? new LongOpenHashSet() : new LongOpenHashSet(previous.loaded);
        scratch = new int[rules.size()];
    }

    public String id() {
        return id;
    }

    /** Whether the dimension is in {@code dimensions.ignored}. */
    public boolean ignored() {
        return ignored;
    }

    public boolean applies(int rule) {
        return applies[rule];
    }

    /** A palette aggregation for one chunk of this dimension (CNT-01), for {@link #chunkLoaded}. */
    public PaletteCounts<B> paletteCounts() {
        return new PaletteCounts<>(counter.blockMatcher, counter.rules.size());
    }

    /** The rules a block state counts for here; the array is shared, not to be changed. */
    public int[] blockRules(B state) {
        return ignored ? NONE : narrow(counter.blockMatcher.rulesFor(state));
    }

    /** The rules an entity type counts for here, before exemptions; shared, not to be changed. */
    public int[] entityRules(E type) {
        return ignored ? NONE : narrow(counter.entityMatcher.rulesFor(type));
    }

    /**
     * A chunk loaded with these block counts, one per rule (entity rules are ignored). The
     * incidents hear of it first, then get the counts of its block rules. An ignored dimension
     * only notes the chunk as loaded, and {@code blockCounts} may be null there.
     */
    public void chunkLoaded(long chunk, int[] blockCounts, long tick) {
        loaded.add(chunk);
        if (ignored) {
            return;
        }
        counter.incidents.loaded(id, chunk);
        blocks.set(chunk, masked(blockCounts, blockRulesHere));
        for (int rule : blockRulesHere) {
            report(chunk, rule, blocks.count(chunk, rule), tick, null);
        }
    }

    /** A chunk unloaded: its counts are dropped and its incidents wait for it to load again. */
    public void chunkUnloaded(long chunk) {
        if (!loaded.remove(chunk) || ignored) {
            return;
        }
        blocks.drop(chunk);
        entities.drop(chunk);
        counter.incidents.unloaded(id, chunk);
    }

    /** A block changed in a loaded chunk; the position is the new block's. */
    public void blockChanged(long chunk, int[] oldRules, int[] newRules, int x, int y, int z, long tick) {
        if (oldRules == newRules || !loaded.contains(chunk)) {
            return;
        }
        blocks.add(chunk, oldRules, -1);
        blocks.add(chunk, newRules, 1);
        Position position = null;
        for (int rule : oldRules) {
            report(chunk, rule, blocks.count(chunk, rule), tick, null);
        }
        for (int rule : newRules) {
            if (position == null
                    && blocks.count(chunk, rule) > counter.rules.get(rule).limit()) {
                position = new Position(x, y, z);
            }
            report(chunk, rule, blocks.count(chunk, rule), tick, position);
        }
    }

    /** An entity counted for {@code rules} was added in a chunk, at this block position. */
    public void entityAdded(long chunk, int[] rules, int x, int y, int z, long tick) {
        if (rules.length == 0) {
            return;
        }
        entities.add(chunk, rules, 1);
        reportEntities(chunk, rules, x, y, z, tick);
    }

    /**
     * An entity counted for {@code rules} left the level. An entity that unloads (with its chunk or
     * its player) leaves the counts but not the incidents.
     */
    public void entityRemoved(long chunk, int[] rules, boolean unloaded, long tick) {
        if (rules.length == 0) {
            return;
        }
        entities.add(chunk, rules, -1);
        if (!unloaded) {
            for (int rule : rules) {
                report(chunk, rule, entities.count(chunk, rule), tick, null);
            }
        }
    }

    /** An entity counted for {@code rules} moved to another chunk, at this block position. */
    public void entityMoved(long from, long to, int[] rules, int x, int y, int z, long tick) {
        if (rules.length == 0 || from == to) {
            return;
        }
        entities.add(from, rules, -1);
        for (int rule : rules) {
            report(from, rule, entities.count(from, rule), tick, null);
        }
        entities.add(to, rules, 1);
        reportEntities(to, rules, x, y, z, tick);
    }

    /**
     * Replaces the counts of a loaded chunk with a fresh count (CNT-03), and gives them all to the
     * incidents.
     *
     * @param blockCounts one count per rule; entity rules are ignored
     * @param entityCounts one count per rule, block rules ignored; null when the chunk's entities
     *     are not loaded, which keeps its entity counts as they are
     * @return whether a count differed from the one kept (drift); false for a chunk not loaded
     */
    public boolean recounted(long chunk, int[] blockCounts, int[] entityCounts, long tick) {
        if (ignored || !loaded.contains(chunk)) {
            return false;
        }
        counter.incidents.recounted(id, chunk);
        boolean drift = blocks.set(chunk, masked(blockCounts, blockRulesHere));
        for (int rule : blockRulesHere) {
            report(chunk, rule, blocks.count(chunk, rule), tick, null);
        }
        if (entityCounts != null) {
            drift |= entities.set(chunk, masked(entityCounts, entityRulesHere));
            for (int rule : entityRulesHere) {
                report(chunk, rule, entities.count(chunk, rule), tick, null);
            }
        }
        return drift;
    }

    /**
     * Sets the entity counts of a chunk, one per rule (block rules ignored), and gives them to the
     * incidents: after a reload, the band counts the entities of every chunk that has some.
     */
    public void entitiesCounted(long chunk, int[] entityCounts, long tick) {
        if (ignored) {
            return;
        }
        entities.set(chunk, masked(entityCounts, entityRulesHere));
        for (int rule : entityRulesHere) {
            report(chunk, rule, entities.count(chunk, rule), tick, null);
        }
    }

    /** The count of a rule in a chunk; 0 for a rule that does not apply here. */
    public int count(long chunk, int rule) {
        ChunkTallies tallies = counter.rules.get(rule).kind() == RuleKind.BLOCKS ? blocks : entities;
        return tallies.count(chunk, rule);
    }

    /**
     * The first rule that one more block or entity of {@code added} would put over its limit in the
     * chunk (DENY-01, DENY-02), or -1. A rule of {@code replaced}, the rules of the block that
     * would be replaced, keeps its count and is never over this way.
     */
    public int overWithOneMore(long chunk, int[] added, int[] replaced) {
        for (int rule : added) {
            if (!contains(replaced, rule)
                    && count(chunk, rule) >= counter.rules.get(rule).limit()) {
                return rule;
            }
        }
        return -1;
    }

    /**
     * The first rule that a placement of several blocks would put over its limit in the chunk
     * (DENY-02), or -1: {@code added} holds the rules of each block placed (both halves of a door
     * or a bed), {@code replaced} those of each block they replace. A rule only goes up by the
     * blocks it gains.
     */
    public int overWith(long chunk, int[][] added, int[][] replaced) {
        for (int[] part : added) {
            for (int rule : part) {
                int gained = occurrences(added, rule) - occurrences(replaced, rule);
                if (gained > 0
                        && count(chunk, rule) + gained > counter.rules.get(rule).limit()) {
                    return rule;
                }
            }
        }
        return -1;
    }

    private static int occurrences(int[][] parts, int rule) {
        int found = 0;
        for (int[] part : parts) {
            if (contains(part, rule)) {
                found++;
            }
        }
        return found;
    }

    private static boolean contains(int[] rules, int rule) {
        for (int r : rules) {
            if (r == rule) {
                return true;
            }
        }
        return false;
    }

    /** Gives every chunk whose count of {@code rule} is above zero. */
    public void forEachCount(int rule, ChunkTallies.ChunkCount consumer) {
        (counter.rules.get(rule).kind() == RuleKind.BLOCKS ? blocks : entities).forEachCount(rule, consumer);
    }

    public boolean loaded(long chunk) {
        return loaded.contains(chunk);
    }

    /**
     * The loaded chunks, kept in an ignored dimension too, so a reload that stops ignoring it
     * knows them; a live view, to copy before the chunks can change.
     */
    public LongSet loadedChunks() {
        return LongSets.unmodifiable(loaded);
    }

    void clearNarrowed() {
        narrowed.clear();
    }

    private int[] narrow(int[] rules) {
        if (everyRule || rules.length == 0) {
            return rules;
        }
        int[] kept = narrowed.get(rules);
        if (kept == null) {
            IntArrayList here = new IntArrayList();
            for (int rule : rules) {
                if (applies[rule]) {
                    here.add(rule);
                }
            }
            kept = here.isEmpty() ? NONE : here.toIntArray();
            narrowed.put(rules, kept);
        }
        return kept;
    }

    private int[] masked(int[] counts, int[] rulesHere) {
        if (counts.length != scratch.length) {
            throw new IllegalArgumentException("expected " + scratch.length + " counts, got " + counts.length);
        }
        Arrays.fill(scratch, 0);
        for (int rule : rulesHere) {
            scratch[rule] = counts[rule];
        }
        return scratch;
    }

    private void reportEntities(long chunk, int[] rules, int x, int y, int z, long tick) {
        Position position = null;
        for (int rule : rules) {
            int count = entities.count(chunk, rule);
            if (position == null && count > counter.rules.get(rule).limit()) {
                position = new Position(x, y, z);
            }
            report(chunk, rule, count, tick, position);
        }
    }

    private void report(long chunk, int rule, int count, long tick, Position position) {
        Incident incident = counter.incidents.update(id, chunk, rule, count, tick);
        if (incident != null) {
            incident.position(position);
            counter.opened.opened(incident);
        }
    }
}
