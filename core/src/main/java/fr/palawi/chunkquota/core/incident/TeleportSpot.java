package fr.palawi.chunkquota.core.incident;

import fr.palawi.chunkquota.core.count.ChunkKeys;

/**
 * The block column {@code /chunkquota tp} sends a player to (CMD-03), who lands at its centre (x +
 * 0.5, z + 0.5): above the incident's main position, or without one the chunk centre, where the band
 * reads {@code y} from the motion-blocking heightmap ({@code onSurface}, {@code y} then 0).
 */
public record TeleportSpot(int x, int y, int z, boolean onSurface) {
    public static TeleportSpot of(Incident incident) {
        Position position = incident.position();
        if (position != null) {
            return new TeleportSpot(position.x(), position.y() + 1, position.z(), false);
        }
        return chunkCentre(incident.chunk());
    }

    /** The centre column of a chunk, on its surface. */
    public static TeleportSpot chunkCentre(long chunk) {
        return new TeleportSpot(ChunkKeys.x(chunk) * 16 + 8, 0, ChunkKeys.z(chunk) * 16 + 8, true);
    }
}
