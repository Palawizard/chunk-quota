package fr.palawi.chunkquota.core.incident;

/** A block position. */
public record Position(int x, int y, int z) {
    /** The coordinates as shown in messages: {@code 120 64 -340}. */
    @Override
    public String toString() {
        return x + " " + y + " " + z;
    }
}
