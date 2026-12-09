package fr.palawi.chunkquota.core;

/**
 * The permission nodes (PERM-01) and the op level a node falls back to when no permission mod
 * defines it.
 */
public enum Permission {
    ALERTS("alerts", 2),
    BYPASS("bypass", 2),
    COMMAND_STATUS("command.status", 2),
    COMMAND_LIST("command.list", 2),
    COMMAND_HERE("command.here", 2),
    COMMAND_TP("command.tp", 2),
    COMMAND_SHOW("command.show", 2),
    COMMAND_ALERTS("command.alerts", 2),
    COMMAND_RELOAD("command.reload", 3),
    COMMAND_TOP("command.top", 2);

    private final String path;
    private final int opLevel;

    Permission(String path, int opLevel) {
        this.path = path;
        this.opLevel = opLevel;
    }

    /** The path after the mod id, as loaders that prefix it themselves want it. */
    public String path() {
        return path;
    }

    /** The full node, {@code chunkquota.command.tp}. */
    public String node() {
        return ModInfo.MOD_ID + "." + path;
    }

    public int opLevel() {
        return opLevel;
    }
}
