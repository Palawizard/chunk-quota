package fr.palawi.chunkquota.core.rules;

import java.util.List;

/** What a rule counts, with the group names its targets can use besides ids and tags. */
public enum RuleKind {
    /** Groups are the mob categories, as named by the game. */
    ENTITIES(
            "entities",
            List.of(
                    "monster",
                    "creature",
                    "ambient",
                    "axolotls",
                    "underground_water_creature",
                    "water_creature",
                    "water_ambient",
                    "misc")),
    /** One group: every block that has a block entity. */
    BLOCKS("blocks", List.of("block_entities"));

    private final String id;
    private final List<String> groups;

    RuleKind(String id, List<String> groups) {
        this.id = id;
        this.groups = groups;
    }

    /** The value of {@code kind} in the config. */
    public String id() {
        return id;
    }

    public List<String> groups() {
        return groups;
    }

    /** The kind with this config value, or null. */
    public static RuleKind fromId(String id) {
        for (RuleKind kind : values()) {
            if (kind.id.equals(id)) {
                return kind;
            }
        }
        return null;
    }
}
