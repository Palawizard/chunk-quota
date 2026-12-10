package fr.palawi.chunkquota.core.action;

import java.util.ArrayDeque;

/**
 * How many removals a pass may still make (REM-03): at most {@code entitiesPerPass} entities and
 * {@code blocksPerPass} blocks a pass, and at most {@code perMinute} removals in any 1200 ticks
 * server-wide. Each removed block or entity is one action. Server thread only.
 */
public final class ActionBudget {
    private static final int MINUTE_TICKS = 1200;

    private final int entitiesPerPass;
    private final int blocksPerPass;
    private final int perMinute;
    private final ArrayDeque<Long> actionTicks = new ArrayDeque<>();
    private int entitiesThisPass;
    private int blocksThisPass;

    public ActionBudget(int entitiesPerPass, int blocksPerPass, int perMinute) {
        if (entitiesPerPass < 0 || blocksPerPass < 0 || perMinute < 0) {
            throw new IllegalArgumentException("caps must not be negative");
        }
        this.entitiesPerPass = entitiesPerPass;
        this.blocksPerPass = blocksPerPass;
        this.perMinute = perMinute;
    }

    /**
     * The budget for a reloaded config: the actions of the last minute still count, so the
     * server-wide cap holds over a reload.
     */
    public ActionBudget reloaded(int newEntitiesPerPass, int newBlocksPerPass, int newPerMinute) {
        ActionBudget next = new ActionBudget(newEntitiesPerPass, newBlocksPerPass, newPerMinute);
        next.actionTicks.addAll(actionTicks);
        return next;
    }

    public void startPass() {
        entitiesThisPass = 0;
        blocksThisPass = 0;
    }

    /** How many of {@code wanted} entity removals may run now; they are counted as done. */
    public int takeEntities(long tick, int wanted) {
        int granted = grant(tick, Math.min(wanted, entitiesPerPass - entitiesThisPass));
        entitiesThisPass += granted;
        return granted;
    }

    /** How many of {@code wanted} block removals may run now; they are counted as done. */
    public int takeBlocks(long tick, int wanted) {
        int granted = grant(tick, Math.min(wanted, blocksPerPass - blocksThisPass));
        blocksThisPass += granted;
        return granted;
    }

    /** Whether an entity removal may still run now, without taking it. */
    public boolean hasEntities(long tick) {
        return entitiesThisPass < entitiesPerPass && minuteLeft(tick) > 0;
    }

    /** Whether a block removal may still run now, without taking it. */
    public boolean hasBlocks(long tick) {
        return blocksThisPass < blocksPerPass && minuteLeft(tick) > 0;
    }

    private int minuteLeft(long tick) {
        while (!actionTicks.isEmpty() && tick - actionTicks.peekFirst() >= MINUTE_TICKS) {
            actionTicks.removeFirst();
        }
        return perMinute - actionTicks.size();
    }

    private int grant(long tick, int wanted) {
        int left = minuteLeft(tick);
        int granted = Math.max(0, Math.min(wanted, left));
        for (int i = 0; i < granted; i++) {
            actionTicks.addLast(tick);
        }
        return granted;
    }
}
