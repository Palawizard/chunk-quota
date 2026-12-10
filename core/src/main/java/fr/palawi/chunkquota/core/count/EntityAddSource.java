package fr.palawi.chunkquota.core.count;

import java.util.Locale;

/** Why an entity is added to a server level, as {@link EntityAddTracker} tells it. */
public enum EntityAddSource {
    DISK,
    WORLD_GENERATION,
    TELEPORT,
    COMMAND,
    /** A conversion, a built golem or wither, a bucket, a duplicated allay: refusing would destroy something. */
    SPARED,
    NEW;

    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
