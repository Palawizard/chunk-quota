package fr.palawi.chunkquota.core.count;

/**
 * Tells why an entity is added. The game only passes "loaded from disk"; world generation and
 * teleports are known from the calls around the add, which mark their start and their end. Hooks
 * only see normal returns, so a call that ends with an exception leaves its mark: {@link
 * #clearLeftMarks} runs where no such call can be running and clears them. Server thread only.
 */
public final class EntityAddTracker {
    private int worldGenerationDepth;
    private int teleportDepth;

    public void enterWorldGeneration() {
        worldGenerationDepth++;
    }

    public void exitWorldGeneration() {
        worldGenerationDepth = Math.max(0, worldGenerationDepth - 1);
    }

    public void enterTeleport() {
        teleportDepth++;
    }

    public void exitTeleport() {
        teleportDepth = Math.max(0, teleportDepth - 1);
    }

    /** Loaded from disk first, then world generation, then teleport, otherwise new. */
    public EntityAddSource sourceOf(boolean loadedFromDisk) {
        if (loadedFromDisk) {
            return EntityAddSource.DISK;
        }
        if (worldGenerationDepth > 0) {
            return EntityAddSource.WORLD_GENERATION;
        }
        return teleportDepth > 0 ? EntityAddSource.TELEPORT : EntityAddSource.NEW;
    }

    /** Clears the marks left by calls that ended with an exception; true when there were some. */
    public boolean clearLeftMarks() {
        boolean left = worldGenerationDepth > 0 || teleportDepth > 0;
        worldGenerationDepth = 0;
        teleportDepth = 0;
        return left;
    }
}
