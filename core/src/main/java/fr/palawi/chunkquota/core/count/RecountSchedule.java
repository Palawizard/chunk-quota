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
     * @return whether a pass ended in this tick, an empty one included
     */
    public boolean tick(Supplier<? extends Collection<T>> loaded, Consumer<T> recount) {
        boolean inPass = next < pass.size();
        if (ticksToNextPass > 0) {
            ticksToNextPass--;
        }
        if (!inPass && ticksToNextPass == 0) {
            pass = new ArrayList<>(loaded.get());
            next = 0;
            ticksToNextPass = intervalTicks;
            inPass = true;
        }
        int end = Math.min(pass.size(), next + chunksPerTick);
        while (next < end) {
            recount.accept(pass.get(next++));
        }
        if (inPass && next >= pass.size()) {
            pass = List.of();
            next = 0;
            return true;
        }
        return false;
    }

    /** Starts the next pass at the next tick, or as soon as the pass under way ends. */
    public void passSoon() {
        ticksToNextPass = 1;
    }

    /** Whether a pass is under way. */
    public boolean running() {
        return next < pass.size();
    }
}
