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

    /**
     * Whether a message to this player goes out now; if so, it is counted as sent. The players
     * whose gap ended are forgotten, so the ones who left are not kept.
     */
    public boolean send(UUID player, long tick) {
        lastSent.values().removeIf(sent -> tick - sent >= gapTicks);
        Long last = lastSent.get(player);
        if (last != null && tick - last < gapTicks) {
            return false;
        }
        lastSent.put(player, tick);
        return true;
    }

    /** How many players are within their gap. */
    int tracked() {
        return lastSent.size();
    }
}
