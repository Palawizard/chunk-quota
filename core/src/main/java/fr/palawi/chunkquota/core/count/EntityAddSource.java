package fr.palawi.chunkquota.mc;

import java.util.Locale;

/**
 * Why an entity is added to a server level. The game only passes "loaded from disk"; world
 * generation and teleports are known from the calls around the add, which all run on the server
 * thread.
 */
public enum EntityAddSource {
    DISK,
    WORLD_GENERATION,
    TELEPORT,
    NEW;

    private static int worldGenerationDepth;
    private static int teleportDepth;

    public static void enterWorldGeneration() {
        worldGenerationDepth++;
    }

    public static void exitWorldGeneration() {
        worldGenerationDepth--;
    }

    public static void enterTeleport() {
        teleportDepth++;
    }

    public static void exitTeleport() {
        teleportDepth--;
    }

    public static EntityAddSource of(boolean loadedFromDisk) {
        if (loadedFromDisk) {
            return DISK;
        }
        if (worldGenerationDepth > 0) {
            return WORLD_GENERATION;
        }
        return teleportDepth > 0 ? TELEPORT : NEW;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
