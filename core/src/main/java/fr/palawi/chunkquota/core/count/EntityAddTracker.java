package fr.palawi.chunkquota.core.count;

import java.util.ArrayList;
import java.util.List;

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
    private int sparedDepth;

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

    /** A call whose adds a refusal would destroy something for (a conversion, a built golem...). */
    public void enterSpared() {
        sparedDepth++;
    }

    public void exitSpared() {
        sparedDepth = Math.max(0, sparedDepth - 1);
    }

    /** Loaded from disk first, then world generation, teleport, command and spared, otherwise new. */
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
        if (commandDepth > 0) {
            return EntityAddSource.COMMAND;
        }
        return sparedDepth > 0 ? EntityAddSource.SPARED : EntityAddSource.NEW;
    }

    /**
     * Clears the marks left by calls that ended with an exception.
     *
     * @return the kinds of call that left one ({@code world generation}, {@code teleport}, {@code
     *     command}, {@code spared add}), empty when none did
     */
    public List<String> clearLeftMarks() {
        List<String> left = new ArrayList<>();
        if (worldGenerationDepth > 0) {
            left.add("world generation");
        }
        if (teleportDepth > 0) {
            left.add("teleport");
        }
        if (commandDepth > 0) {
            left.add("command");
        }
        if (sparedDepth > 0) {
            left.add("spared add");
        }
        worldGenerationDepth = 0;
        teleportDepth = 0;
        commandDepth = 0;
        sparedDepth = 0;
        return left;
    }
}
