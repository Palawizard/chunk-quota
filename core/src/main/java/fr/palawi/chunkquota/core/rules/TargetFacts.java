package fr.palawi.chunkquota.core.rules;

/**
 * What the game knows about a block state or an entity type, given by the band so that rule
 * matching needs no Minecraft class.
 *
 * @param <K> the band's block state or entity type class
 */
public interface TargetFacts<K> {
    /** The registry id, such as {@code minecraft:hopper}. */
    String id(K key);

    /** Whether the key is in the tag {@code namespace:path} (no {@code #}). */
    boolean hasTag(K key, String tag);

    /** Whether the key is in a group of its rule kind ({@link RuleKind#groups()}). */
    boolean inGroup(K key, String group);

    /** Whether the registry of this kind holds the id. */
    boolean knownId(String id);

    /** Whether the tag {@code namespace:path} (no {@code #}) exists for this kind. */
    boolean knownTag(String tag);
}
