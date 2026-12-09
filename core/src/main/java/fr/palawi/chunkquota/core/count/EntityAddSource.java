package fr.palawi.chunkquota.core.count;

import java.util.Locale;

/** Why an entity is added to a server level, as {@link EntityAddTracker} tells it. */
public enum EntityAddSource {
    DISK,
    WORLD_GENERATION,
    TELEPORT,
    COMMAND,
    NEW;

    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
