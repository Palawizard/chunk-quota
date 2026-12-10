package fr.palawi.chunkquota.core.rules;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

/**
 * The rules of one kind that a block state or entity type matches, worked out once per key and
 * then read from a cache. Keys are compared by identity: the game has one instance per block
 * state and per entity type. Server thread only. {@link #clear()} runs when tags may have changed
 * (datapack reload); a config reload builds a new matcher.
 *
 * @param <K> the band's block state or entity type class
 */
public final class RuleMatcher<K> {
    private static final int[] NONE = new int[0];

    private final RuleSet rules;
    private final TargetFacts<K> facts;
    private final int[] candidates;
    private final Reference2ObjectOpenHashMap<K, int[]> cache = new Reference2ObjectOpenHashMap<>();
    private final Object2ObjectOpenHashMap<IntArrayList, int[]> interned = new Object2ObjectOpenHashMap<>();

    RuleMatcher(RuleSet rules, RuleKind kind, TargetFacts<K> facts) {
        this.rules = rules;
        this.facts = facts;
        IntArrayList ofKind = new IntArrayList();
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).kind() == kind) {
                ofKind.add(i);
            }
        }
        candidates = ofKind.toIntArray();
    }

    /**
     * The indexes in the rule set of every rule the key matches, in rule order. The array is
     * shared: callers must not change it. Keys that match the same rules get the same array, so a
     * block that only changes state (a hopper powered by redstone) compares equal by identity.
     */
    public int[] rulesFor(K key) {
        int[] matched = cache.get(key);
        if (matched == null) {
            matched = match(key);
            cache.put(key, matched);
        }
        return matched;
    }

    public void clear() {
        cache.clear();
    }

    private int[] match(K key) {
        IntArrayList matched = new IntArrayList();
        for (int index : candidates) {
            if (rules.get(index).matches(key, facts)) {
                matched.add(index);
            }
        }
        if (matched.isEmpty()) {
            return NONE;
        }
        int[] shared = interned.get(matched);
        if (shared == null) {
            shared = matched.toIntArray();
            interned.put(matched, shared);
        }
        return shared;
    }
}
