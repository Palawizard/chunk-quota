package fr.palawi.chunkquota.core.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;

import fr.palawi.chunkquota.core.count.ChunkKeys;
import org.junit.jupiter.api.Test;

class TeleportSpotTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final long CHUNK = ChunkKeys.pack(7, -22);

    private final IncidentRegistry registry = new IncidentRegistry(IncidentRegistryTest.rules(), 200, 20);

    @Test
    void anIncidentWithAMainPositionSendsThePlayerJustAboveIt() {
        Incident incident = registry.update(OVERWORLD, CHUNK, 0, 99, 0);
        incident.position(new Position(115, -12, -347));
        assertEquals(new TeleportSpot(115, -11, -347, false), TeleportSpot.of(incident));
    }

    @Test
    void anIncidentWithoutAMainPositionSendsThePlayerToTheSurfaceOfTheChunkCentre() {
        Incident incident = registry.update(OVERWORLD, CHUNK, 0, 99, 0);
        assertEquals(new TeleportSpot(120, 0, -344, true), TeleportSpot.of(incident));
        assertEquals(TeleportSpot.of(incident), TeleportSpot.chunkCentre(CHUNK));
    }
}
