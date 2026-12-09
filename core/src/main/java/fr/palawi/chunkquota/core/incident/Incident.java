package fr.palawi.chunkquota.core.incident;

import java.util.ArrayList;
import java.util.List;

/**
 * One chunk over one rule's limit (INC-01). The registry changes it on the server thread; the
 * band reads it there too.
 */
public final class Incident {
    private final int id;
    private final String dimension;
    private final long chunk;
    private int rule;
    private final String ruleName;
    private int limit;
    private final long openedTick;
    private final List<String> actions = new ArrayList<>();
    private Position position;
    private int count;
    private long closedTick = -1;
    long underSinceTick = -1;
    boolean chunkUnloaded;
    boolean blocksStale;

    Incident(int id, String dimension, long chunk, int rule, String ruleName, int limit, int count, long openedTick) {
        this.id = id;
        this.dimension = dimension;
        this.chunk = chunk;
        this.rule = rule;
        this.ruleName = ruleName;
        this.limit = limit;
        this.count = count;
        this.openedTick = openedTick;
    }

    public int id() {
        return id;
    }

    public String dimension() {
        return dimension;
    }

    /** The packed chunk key. */
    public long chunk() {
        return chunk;
    }

    /** The rule's index in the rule set in use. */
    public int rule() {
        return rule;
    }

    public String ruleName() {
        return ruleName;
    }

    public int limit() {
        return limit;
    }

    /** The last count measured while the incident was open. */
    public int count() {
        return count;
    }

    void count(int count) {
        this.count = count;
    }

    /** The block or entity that crossed the limit, or the first target found; null until known. */
    public Position position() {
        return position;
    }

    public void position(Position position) {
        this.position = position;
    }

    public long openedTick() {
        return openedTick;
    }

    public boolean open() {
        return closedTick < 0;
    }

    /** The tick it closed, or -1 while open. */
    public long closedTick() {
        return closedTick;
    }

    /** The config was reloaded: the rule has this index and limit now. */
    void rekey(int rule, int limit) {
        this.rule = rule;
        this.limit = limit;
    }

    void close(long tick) {
        closedTick = tick;
    }

    /** What the mod did about it, oldest first; an unmodifiable view. */
    public List<String> actions() {
        return List.copyOf(actions);
    }

    public void addAction(String action) {
        actions.add(action);
    }
}
