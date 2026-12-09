package fr.palawi.chunkquota.core.count;

/**
 * Tells why an entity is added. The game only passes "loaded from disk"; world generation,
 * teleports and commands (a player, the console, a command block or a datapack function) are
 * known from the calls around the add, which mark their start and their end. Hooks
 * only see normal returns, so a call that ends with an exception leaves its mark: {@link
 * #clearLeftMarks} runs where no such call can be running and clears them. Server thread only.
 */
public final class EntityAddTracker {
    private int worldGenerationDepth;
    private int teleportDepth;
    private int commandDepth;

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

    public void enterCommand() {
        commandDepth++;
    }

    public void exitCommand() {
        commandDepth = Math.max(0, commandDepth - 1);
    }

    /** Loaded from disk first, then world generation, then teleport, then command, otherwise new. */
    public EntityAddSource sourceOf(boolean loadedFromDisk) {
        if (loadedFromDisk) {
            return EntityAddSource.DISK;
        }
        if (worldGenerationDepth > 0) {
            return EntityAddSource.WORLD_GENERATION;
        }
        if (teleportDepth > 0) {
            return EntityAddSource.TELEPORT;
        }
        return commandDepth > 0 ? EntityAddSource.COMMAND : EntityAddSource.NEW;
    }

    /** Clears the marks left by calls that ended with an exception; true when there were some. */
    public boolean clearLeftMarks() {
        boolean left = worldGenerationDepth > 0 || teleportDepth > 0 || commandDepth > 0;
        worldGenerationDepth = 0;
        teleportDepth = 0;
        commandDepth = 0;
        return left;
    }
}
