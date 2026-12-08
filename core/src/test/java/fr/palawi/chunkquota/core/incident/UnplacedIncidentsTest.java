package fr.palawi.chunkquota.core.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.palawi.chunkquota.core.count.ChunkKeys;
import java.util.List;
import org.junit.jupiter.api.Test;

class UnplacedIncidentsTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final long CHUNK = ChunkKeys.pack(7, -22);
    private static final long OTHER = ChunkKeys.pack(8, -22);

    private final IncidentRegistry registry = new IncidentRegistry(IncidentRegistryTest.rules(), 200, 20);
    private final UnplacedIncidents unplaced = new UnplacedIncidents();

    private Incident open(String dimension, long chunk, int rule) {
        Incident incident = registry.update(dimension, chunk, rule, 99, 0);
        unplaced.add(incident);
        return incident;
    }

    @Test
    void givesOnlyTheIncidentsOfTheChunkTaken() {
        Incident here = open(OVERWORLD, CHUNK, 0);
        Incident otherChunk = open(OVERWORLD, OTHER, 0);
        Incident otherDimension = open(NETHER, CHUNK, 0);
        Incident hereToo = open(OVERWORLD, CHUNK, 1);
        assertEquals(List.of(here, hereToo), unplaced.take(OVERWORLD, CHUNK));
        assertEquals(List.of(), unplaced.take(OVERWORLD, CHUNK));
        assertEquals(List.of(otherChunk, otherDimension), unplaced.takeAll());
        assertTrue(unplaced.isEmpty());
    }

    @Test
    void dropsTheIncidentsClosedBeforeTheyWerePlaced() {
        Incident closed = open(OVERWORLD, CHUNK, 0);
        Incident stillOpen = open(OVERWORLD, OTHER, 0);
        registry.update(OVERWORLD, CHUNK, 0, 0, 1);
        registry.tick(21, incident -> {});
        unplaced.dropClosed();
        assertEquals(List.of(stillOpen), unplaced.takeAll());
        assertFalse(closed.open());
    }
}
