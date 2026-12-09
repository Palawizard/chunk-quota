package fr.palawi.chunkquota.core.alert;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Which action bar messages reach a player who is not staff (MSG-01): at most one every {@code
 * gapTicks} per player; the ones in between are dropped. Server thread only.
 */
public final class PlayerNotices {
    private final int gapTicks;
    private final Map<UUID, Long> lastSent = new HashMap<>();

    public PlayerNotices(int gapTicks) {
        if (gapTicks < 0) {
            throw new IllegalArgumentException("gap must not be negative");
        }
        this.gapTicks = gapTicks;
    }

    /** Whether a message to this player goes out now; if so, it is counted as sent. */
    public boolean send(UUID player, long tick) {
        Long last = lastSent.get(player);
        if (last != null && tick - last < gapTicks) {
            return false;
        }
        lastSent.put(player, tick);
        return true;
    }

    /** The player left: their gap is forgotten. */
    public void forget(UUID player) {
        lastSent.remove(player);
    }
}
