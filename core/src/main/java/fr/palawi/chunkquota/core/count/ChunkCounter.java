package fr.palawi.chunkquota.core.count;

import fr.palawi.chunkquota.core.incident.Incident;
import fr.palawi.chunkquota.core.incident.IncidentRegistry;
import fr.palawi.chunkquota.core.rules.Rule;
import fr.palawi.chunkquota.core.rules.RuleMatcher;
import fr.palawi.chunkquota.core.rules.RuleSet;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The counts of every dimension and the incidents they open (CNT-01 to CNT-03, ALR-02), fed by
 * the band's hooks through {@link DimensionCounts}. Server thread only.
 *
 * @param <B> the band's block state class
 * @param <E> the band's entity type class
 */
public final class ChunkCounter<B, E> {
    /** Told of each incident a count opens; its position is set when the count came with one. */
    @FunctionalInterface
    public interface Opened {
        void opened(Incident incident);
    }

    final RuleSet rules;
    final RuleMatcher<B> blockMatcher;
    final RuleMatcher<E> entityMatcher;
    final IncidentRegistry incidents;
    final Opened opened;
    private final List<String> ignoredDimensions;
    private final Map<String, DimensionCounts<B, E>> dimensions = new LinkedHashMap<>();

    public ChunkCounter(
            RuleSet rules,
            RuleMatcher<B> blockMatcher,
            RuleMatcher<E> entityMatcher,
            IncidentRegistry incidents,
            List<String> ignoredDimensions,
            Opened opened) {
        this.rules = rules;
        this.blockMatcher = blockMatcher;
        this.entityMatcher = entityMatcher;
        this.incidents = incidents;
        this.ignoredDimensions = List.copyOf(ignoredDimensions);
        this.opened = opened;
    }

    /**
     * The counter for a reloaded config (CFG-02): every dimension seen so far keeps its loaded
     * chunks and the block counts of the rules kept by name, kind and targets, which the next
     * recount checks; a rule kept by name whose targets changed counts from zero until that
     * recount. The band then counts the loaded entities again.
     *
     * @param newOpened told of the incidents the new counter opens
     */
    public ChunkCounter<B, E> reloaded(
            RuleSet newRules,
            RuleMatcher<B> newBlockMatcher,
            RuleMatcher<E> newEntityMatcher,
            IncidentRegistry newIncidents,
            List<String> newIgnoredDimensions,
            Opened newOpened) {
        ChunkCounter<B, E> next = new ChunkCounter<>(
                newRules, newBlockMatcher, newEntityMatcher, newIncidents, newIgnoredDimensions, newOpened);
        int[] newIndexOfOld = new int[rules.size()];
        for (int old = 0; old < rules.size(); old++) {
            Rule rule = rules.get(old);
            int index = newRules.indexOf(rule.name());
            boolean sameCounts = index >= 0
                    && newRules.get(index).kind() == rule.kind()
                    && newRules.get(index).targets().equals(rule.targets());
            newIndexOfOld[old] = sameCounts ? index : -1;
        }
        for (DimensionCounts<B, E> dimension : dimensions.values()) {
            String id = dimension.id();
            next.dimensions.put(
                    id, new DimensionCounts<>(next, id, next.ignoredDimensions.contains(id), dimension, newIndexOfOld));
        }
        return next;
    }

    /** The counts of a dimension, made on first use; the band keeps the handle per level. */
    public DimensionCounts<B, E> dimension(String id) {
        return dimensions.computeIfAbsent(id, d -> new DimensionCounts<>(this, d, ignoredDimensions.contains(d)));
    }

    /** The dimensions seen so far, in the order they were first used. */
    public Collection<DimensionCounts<B, E>> dimensions() {
        return Collections.unmodifiableCollection(dimensions.values());
    }

    /**
     * Tags may have changed (datapack reload): the matchers work every key out again. Counts made
     * with the old tags stay until the next recount.
     */
    public void tagsChanged() {
        blockMatcher.clear();
        entityMatcher.clear();
        for (DimensionCounts<B, E> dimension : dimensions.values()) {
            dimension.clearNarrowed();
        }
    }

    public RuleSet rules() {
        return rules;
    }

    public IncidentRegistry incidents() {
        return incidents;
    }
}
