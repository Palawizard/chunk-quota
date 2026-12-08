package fr.palawi.chunkquota.core.count;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * When the recount pass runs (CNT-03). A pass starts every {@code intervalTicks} server ticks, or
 * as soon as the previous one ends if it took longer. It works on the chunks loaded when it
 * starts, at most {@code chunksPerTick} a tick; the band skips a chunk that unloaded meanwhile.
 * Counted in ticks, so a frozen game (the band does not call {@link #tick}) stops it.
 *
 * @param <T> what the band needs to find a chunk again (dimension and chunk key)
 */
public final class RecountSchedule<T> {
    private final int intervalTicks;
    private final int chunksPerTick;
    private int ticksToNextPass;
    private List<T> pass = List.of();
    private int next;

    public RecountSchedule(int intervalTicks, int chunksPerTick) {
        if (intervalTicks < 1 || chunksPerTick < 1) {
            throw new IllegalArgumentException("interval and chunks per tick must be at least 1");
        }
        this.intervalTicks = intervalTicks;
        this.chunksPerTick = chunksPerTick;
        this.ticksToNextPass = intervalTicks;
    }

    /**
     * Runs one server tick: starts a pass when it is due, then hands at most
     * {@code chunksPerTick} chunks of the current pass to {@code recount}.
     *
     * @param loaded the loaded chunks, asked only when a pass starts
     */
    public void tick(Supplier<? extends Collection<T>> loaded, Consumer<T> recount) {
        if (ticksToNextPass > 0) {
            ticksToNextPass--;
        }
        if (next >= pass.size() && ticksToNextPass == 0) {
            pass = new ArrayList<>(loaded.get());
            next = 0;
            ticksToNextPass = intervalTicks;
        }
        int end = Math.min(pass.size(), next + chunksPerTick);
        while (next < end) {
            recount.accept(pass.get(next++));
        }
        if (next >= pass.size() && !pass.isEmpty()) {
            pass = List.of();
            next = 0;
        }
    }

    /** Whether a pass is under way. */
    public boolean running() {
        return next < pass.size();
    }
}
