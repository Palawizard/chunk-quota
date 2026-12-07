package fr.palawi.chunkquota.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ModInfoTest {
    @Test
    void loadedLineNamesTheLoaderAndTheBand() {
        assertEquals(
                "[chunkquota] loaded on neoforge, band 1.21-1.21.4", ModInfo.loadedLine("neoforge", "1.21-1.21.4"));
    }

    @Test
    void versionLineNamesTheMod() {
        assertEquals("Chunk Quota 0.1.0", ModInfo.versionLine("0.1.0"));
    }

    @Test
    void blankValuesAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> ModInfo.loadedLine(" ", "1.21-1.21.4"));
        assertThrows(IllegalArgumentException.class, () -> ModInfo.loadedLine("neoforge", null));
        assertThrows(IllegalArgumentException.class, () -> ModInfo.versionLine(""));
    }
}
