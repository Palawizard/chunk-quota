package fr.palawi.chunkquota.core.alert;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Which alert lines reach staff chat (ALR-03); the console and the log get every line anyway.
 * After a line for a (dimension, chunk, rule), the next ones wait out {@code cooldownTicks},
 * unless they report an action. On top, at most {@code maxLinesPerMinute} lines go out in any
 * 1200 ticks; the lines past it are counted and reported in one line as soon as the window has
 * room again. Server thread only.
 */
public final class AlertGate {
    private static final int MINUTE_TICKS = 1200;

    public enum Decision {
        SEND,
        /** Held back by the cooldown of its chunk and rule: dropped. */
        COOLDOWN,
        /** Held back by the server-wide cap: counted for the folded line. */
        FOLDED
    }

    private record Key(String dimension, long chunk, int rule) {}

    private final int cooldownTicks;
    private final int maxLinesPerMinute;
    private final Map<Key, Long> lastLine = new HashMap<>();
    private final ArrayDeque<Long> sentTicks = new ArrayDeque<>();
    private int folded;

    public AlertGate(int cooldownTicks, int maxLinesPerMinute) {
        if (cooldownTicks < 0 || maxLinesPerMinute < 1) {
            throw new IllegalArgumentException("cooldown must not be negative and the cap at least 1");
        }
        this.cooldownTicks = cooldownTicks;
        this.maxLinesPerMinute = maxLinesPerMinute;
    }

    /**
     * The gate for a reloaded config: the folded lines and the lines of the last minute go on, so
     * the server-wide cap holds over a reload; the cooldowns per chunk and rule start over, since
     * the rule indexes change.
     */
    public AlertGate reloaded(int newCooldownTicks, int newMaxLinesPerMinute) {
        AlertGate next = new AlertGate(newCooldownTicks, newMaxLinesPerMinute);
        next.sentTicks.addAll(sentTicks);
        next.folded = folded;
        return next;
    }

    /**
     * Decides for one alert line about a chunk and rule.
     *
     * @param action whether the line reports an action, which the cooldown never holds back
     */
    public Decision offer(String dimension, long chunk, int rule, long tick, boolean action) {
        Key key = new Key(dimension, chunk, rule);
        Long last = lastLine.get(key);
        if (!action && last != null && tick - last < cooldownTicks) {
            return Decision.COOLDOWN;
        }
        if (!hasRoom(tick)) {
            folded++;
            return Decision.FOLDED;
        }
        sentTicks.addLast(tick);
        lastLine.put(key, tick);
        return Decision.SEND;
    }

    /**
     * Called each tick: the number of lines folded since the last report, once the window has
     * room for the folded line (which then takes a slot); 0 otherwise. Also forgets the
     * cooldowns that ran out.
     */
    public int takeFolded(long tick) {
        lastLine.values().removeIf(last -> tick - last >= cooldownTicks);
        if (folded == 0 || !hasRoom(tick)) {
            return 0;
        }
        sentTicks.addLast(tick);
        int count = folded;
        folded = 0;
        return count;
    }

    private boolean hasRoom(long tick) {
        while (!sentTicks.isEmpty() && tick - sentTicks.peekFirst() >= MINUTE_TICKS) {
            sentTicks.removeFirst();
        }
        return sentTicks.size() < maxLinesPerMinute;
    }
}
