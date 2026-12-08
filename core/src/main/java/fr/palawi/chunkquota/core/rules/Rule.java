package fr.palawi.chunkquota.core.rules;

import java.util.List;

/**
 * A limit per chunk on the blocks or entities that match any of its targets.
 *
 * @param dimensions the dimension ids the rule applies in; empty for every dimension
 */
public record Rule(String name, RuleKind kind, List<Target> targets, int limit, List<String> dimensions) {
    public Rule {
        targets = List.copyOf(targets);
        dimensions = List.copyOf(dimensions);
    }

    public boolean appliesIn(String dimension) {
        return dimensions.isEmpty() || dimensions.contains(dimension);
    }

    public <K> boolean matches(K key, TargetFacts<K> facts) {
        for (Target target : targets) {
            if (target.matches(key, facts)) {
                return true;
            }
        }
        return false;
    }
}
