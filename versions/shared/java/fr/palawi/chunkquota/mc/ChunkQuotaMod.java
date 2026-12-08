package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.ModInfo;

/** State shared by the loader entry points and the mixins of every band. */
public final class ChunkQuotaMod {
    private static volatile String version = "unknown";

    private ChunkQuotaMod() {}

    public static void init(String modVersion) {
        if (modVersion == null || modVersion.isBlank()) {
            throw new IllegalArgumentException("The loader gave no version for " + ModInfo.MOD_ID + ".");
        }
        version = modVersion;
    }

    public static String version() {
        return version;
    }
}
