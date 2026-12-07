package fr.palawi.chunkquota.mc;

/** State shared by the loader entry points and the mixins of every band. */
public final class ChunkQuotaMod {
    private static volatile String version = "unknown";

    private ChunkQuotaMod() {}

    public static void init(String modVersion) {
        if (modVersion != null && !modVersion.isBlank()) {
            version = modVersion;
        }
    }

    public static String version() {
        return version;
    }
}
