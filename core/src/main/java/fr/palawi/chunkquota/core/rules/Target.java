package fr.palawi.chunkquota.core.rules;

import java.util.regex.Pattern;

/**
 * One target of a rule: a registry id ({@code minecraft:cow}), a tag ({@code #minecraft:beds}) or
 * a group of the rule's kind ({@code monster}, {@code block_entities}). Ids and tags need their
 * namespace, so a plain word is always a group.
 */
public record Target(Type type, String value) {
    public enum Type {
        ID,
        TAG,
        GROUP
    }

    static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** Reads a target of a rule of this kind; the exception message says what is wrong. */
    public static Target parse(String text, RuleKind kind) {
        if (text.startsWith("#")) {
            String tag = text.substring(1);
            if (RESOURCE_ID.matcher(tag).matches()) {
                return new Target(Type.TAG, tag);
            }
            throw new IllegalArgumentException("\"" + text + "\" is not a tag such as \"#minecraft:beds\"");
        }
        if (RESOURCE_ID.matcher(text).matches()) {
            return new Target(Type.ID, text);
        }
        if (kind.groups().contains(text)) {
            return new Target(Type.GROUP, text);
        }
        throw new IllegalArgumentException("\"" + text + "\" is not an id with its namespace (\"minecraft:"
                + (kind == RuleKind.BLOCKS ? "hopper" : "cow") + "\"), a tag (\"#namespace:path\") or one of "
                + String.join(", ", kind.groups()));
    }

    public <K> boolean matches(K key, TargetFacts<K> facts) {
        return switch (type) {
            case ID -> value.equals(facts.id(key));
            case TAG -> facts.hasTag(key, value);
            case GROUP -> facts.inGroup(key, value);
        };
    }

    /** The target as written in the config. */
    @Override
    public String toString() {
        return type == Type.TAG ? "#" + value : value;
    }
}
