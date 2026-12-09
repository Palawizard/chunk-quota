package fr.palawi.chunkquota.core.alert;

import fr.palawi.chunkquota.core.count.ChunkKeys;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * When a refusal (DENY-01, DENY-02) is logged: the first one of a (dimension, chunk, rule) at once,
 * the next ones folded during {@code cooldownTicks} and logged as one line with their number when
 * the cooldown ends. Rules are keyed by name, so a reload keeps the folding. Server thread only.
 */
public final class RefusalLog {
    /** A log line to write: the refusals of a rule in a chunk since the previous line. */
    public record Line(String dimension, long chunk, String rule, int refusals) {
        /** {@code Refused 3 cows in minecraft:overworld, chunk 255 254}. */
        public String text() {
            return "Refused " + refusals + " " + rule + " in " + dimension + ", chunk " + ChunkKeys.x(chunk) + " "
                    + ChunkKeys.z(chunk);
        }
    }

    /** Takes the lines to write. */
    public interface Writer {
        void write(Line line);
    }

    private record Key(String dimension, long chunk, String rule) {}

    private static final class Folded {
        long lineTick;
        int pending;

        Folded(long lineTick) {
            this.lineTick = lineTick;
        }
    }

    private final int cooldownTicks;
    private final Map<Key, Folded> folded = new HashMap<>();

    public RefusalLog(int cooldownTicks) {
        if (cooldownTicks < 0) {
            throw new IllegalArgumentException("cooldown must not be negative");
        }
        this.cooldownTicks = cooldownTicks;
    }

    /** A refusal; the line is written now when none was for this chunk and rule during the cooldown. */
    public void refused(String dimension, long chunk, String rule, long tick, Writer writer) {
        Key key = new Key(dimension, chunk, rule);
        Folded entry = folded.get(key);
        if (entry == null) {
            folded.put(key, new Folded(tick));
            writer.write(new Line(dimension, chunk, rule, 1));
        } else {
            entry.pending++;
        }
    }

    /** Writes every folded refusal now: the config is replaced. */
    public void flush(Writer writer) {
        for (Map.Entry<Key, Folded> entry : folded.entrySet()) {
            Key key = entry.getKey();
            if (entry.getValue().pending > 0) {
                writer.write(new Line(key.dimension(), key.chunk(), key.rule(), entry.getValue().pending));
            }
        }
        folded.clear();
    }

    /** Writes the folded refusals whose cooldown ended, and forgets the chunks with none left. */
    public void tick(long tick, Writer writer) {
        Iterator<Map.Entry<Key, Folded>> entries = folded.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<Key, Folded> entry = entries.next();
            Folded value = entry.getValue();
            if (tick - value.lineTick < cooldownTicks) {
                continue;
            }
            if (value.pending == 0) {
                entries.remove();
            } else {
                Key key = entry.getKey();
                writer.write(new Line(key.dimension(), key.chunk(), key.rule(), value.pending));
                value.pending = 0;
                value.lineTick = tick;
            }
        }
    }
}
