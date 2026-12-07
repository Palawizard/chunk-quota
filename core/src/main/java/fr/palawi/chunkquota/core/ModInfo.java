package fr.palawi.chunkquota.core;

public final class ModInfo {
    public static final String MOD_ID = "chunkquota";
    public static final String MOD_NAME = "Chunk Quota";

    private ModInfo() {}

    public static String loadedLine(String loader, String band) {
        requireText(loader, "loader");
        requireText(band, "band");
        return "[" + MOD_ID + "] loaded on " + loader + ", band " + band;
    }

    public static String versionLine(String version) {
        requireText(version, "version");
        return MOD_NAME + " " + version;
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
