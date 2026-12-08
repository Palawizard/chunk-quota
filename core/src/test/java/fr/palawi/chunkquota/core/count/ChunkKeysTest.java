package fr.palawi.chunkquota.core.count;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChunkKeysTest {
    /** Values printed by {@code ChunkPos.asLong} of NeoForge 21.1.268 (Minecraft 1.21.1). */
    @ParameterizedTest
    @CsvSource({
        "0, 0, 0",
        "1, 0, 1",
        "0, 1, 4294967296",
        "-1, 0, 4294967295",
        "0, -1, -4294967296",
        "-1, -1, -1",
        "250, 251, 1078036791546",
        "-1875000, 1874999, 8053063678125000",
        "1874999, -1875000, -8053063678125001",
        "123456, -654321, -2810287295962560",
    })
    void packsLikeTheGame(int x, int z, long key) {
        assertEquals(key, ChunkKeys.pack(x, z));
        assertEquals(x, ChunkKeys.x(key));
        assertEquals(z, ChunkKeys.z(key));
    }
}
