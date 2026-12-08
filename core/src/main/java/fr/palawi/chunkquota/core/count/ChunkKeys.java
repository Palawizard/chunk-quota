package fr.palawi.chunkquota.core.count;

/** Chunk coordinates packed in a long with the bit layout of the game's {@code ChunkPos.asLong} (CNT-05). */
public final class ChunkKeys {
    private ChunkKeys() {}

    public static long pack(int chunkX, int chunkZ) {
        return (chunkX & 0xFFFFFFFFL) | (chunkZ & 0xFFFFFFFFL) << 32;
    }

    public static int x(long key) {
        return (int) key;
    }

    public static int z(long key) {
        return (int) (key >>> 32);
    }
}
