package fr.palawi.chunkquota.core.incident;

import fr.palawi.chunkquota.core.rules.Rule;
import fr.palawi.chunkquota.core.rules.RuleKind;
import fr.palawi.chunkquota.core.rules.RuleSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The incidents of the server run (INC-01, ALR-02), in memory only. A (dimension, chunk, rule)
 * has at most one open incident. It opens when the count goes over the rule's limit and stays
 * open while the chunk is unloaded; it closes once the chunk is loaded and has stayed at or under
 * the limit for {@code closeAfterTicks}. Ids grow from 1. Past {@code keep} incidents, the oldest
 * closed ones are dropped; an open incident is never dropped, since it must still close and log
 * its close, so the list can hold more than {@code keep} while more are open. Server thread only.
 */
public final class IncidentRegistry {
    private final RuleSet rules;
    private final int keep;
    private final int closeAfterTicks;
    private final List<Incident> incidents = new ArrayList<>();
    private final Map<String, Long2ObjectOpenHashMap<Incident[]>> open = new HashMap<>();
    private int nextId = 1;

    public IncidentRegistry(RuleSet rules, int keep, int closeAfterTicks) {
        if (keep < 1 || closeAfterTicks < 0) {
            throw new IllegalArgumentException("keep must be at least 1 and the close delay not negative");
        }
        this.rules = rules;
        this.keep = keep;
        this.closeAfterTicks = closeAfterTicks;
    }

    /**
     * Takes a new count of a rule in a chunk. The band calls it when a count changes, when the
     * chunk loads (for its block rules, so an incident whose blocks are gone can close) and at
     * each recount. Between {@link #unloaded} and {@link #loaded}, the counts of an open incident's chunk
     * are ignored: the removals of an unload would otherwise start its countdown. So are those of an
     * incident whose block rule a reload gave other targets, until its chunk loads or is recounted
     * ({@link #recounted}): its block counts start from zero.
     *
     * @return the incident this count opened, or null; the band sets its position
     */
    public Incident update(String dimension, long chunk, int rule, int count, long tick) {
        int limit = rules.get(rule).limit();
        Long2ObjectOpenHashMap<Incident[]> chunks = open.get(dimension);
        Incident[] byRule = chunks == null ? null : chunks.get(chunk);
        Incident current = byRule == null ? null : byRule[rule];
        if (current != null) {
            if (current.chunkUnloaded || current.blocksStale) {
                return null;
            }
            current.count(count);
            if (count > limit) {
                current.underSinceTick = -1;
            } else if (current.underSinceTick < 0) {
                current.underSinceTick = tick;
            }
            return null;
        }
        if (count <= limit) {
            return null;
        }
        Incident incident =
                new Incident(nextId++, dimension, chunk, rule, rules.get(rule).name(), limit, count, tick);
        if (byRule == null) {
            byRule = new Incident[rules.size()];
            open.computeIfAbsent(dimension, d -> new Long2ObjectOpenHashMap<>()).put(chunk, byRule);
        }
        byRule[rule] = incident;
        incidents.add(incident);
        dropClosedPastKeep();
        return incident;
    }

    /**
     * The chunk unloaded: its incidents stay open, their close countdown stops and its counts are
     * ignored until it loads again.
     */
    public void unloaded(String dimension, long chunk) {
        for (Incident incident : openIn(dimension, chunk)) {
            if (incident != null) {
                incident.underSinceTick = -1;
                incident.chunkUnloaded = true;
            }
        }
    }

    /** The chunk loaded again; the band calls it before giving the chunk's counts. */
    public void loaded(String dimension, long chunk) {
        for (Incident incident : openIn(dimension, chunk)) {
            if (incident != null) {
                incident.chunkUnloaded = false;
                incident.blocksStale = false;
            }
        }
    }

    /** The chunk is recounted; called before its fresh counts are given. */
    public void recounted(String dimension, long chunk) {
        for (Incident incident : openIn(dimension, chunk)) {
            if (incident != null) {
                incident.blocksStale = false;
            }
        }
    }

    private Incident[] openIn(String dimension, long chunk) {
        Long2ObjectOpenHashMap<Incident[]> chunks = open.get(dimension);
        Incident[] byRule = chunks == null ? null : chunks.get(chunk);
        return byRule == null ? new Incident[0] : byRule;
    }

    /**
     * The registry for a reloaded config (CFG-02), with the incidents and ids of this one. An open
     * incident follows its rule by name to its new index and limit, and its close countdown starts
     * or stops against the new limit. It closes when the new config has no rule of that name and
     * kind, or when that rule no longer counts in its dimension (out of the rule's dimensions, or
     * the dimension ignored), since no count would reach it any more. When the rule counts blocks
     * and its targets changed, the incident keeps its count and its countdown stays stopped until
     * its chunk loads or is recounted, over any reload in between.
     *
     * @param closed told of each incident closed this way, to log it
     */
    public IncidentRegistry reloaded(
            RuleSet newRules,
            List<String> newIgnoredDimensions,
            int newKeep,
            int newCloseAfterTicks,
            long tick,
            Consumer<Incident> closed) {
        IncidentRegistry next = new IncidentRegistry(newRules, newKeep, newCloseAfterTicks);
        next.nextId = nextId;
        for (Incident incident : incidents) {
            if (incident.open()) {
                int index = newRules.indexOf(incident.ruleName());
                Rule old = rules.get(incident.rule());
                if (index < 0
                        || newRules.get(index).kind() != old.kind()
                        || !newRules.get(index).appliesIn(incident.dimension())
                        || newIgnoredDimensions.contains(incident.dimension())) {
                    incident.close(tick);
                    closed.accept(incident);
                } else {
                    int limit = newRules.get(index).limit();
                    incident.rekey(index, limit);
                    incident.blocksStale |= old.kind() == RuleKind.BLOCKS
                            && !newRules.get(index).targets().equals(old.targets());
                    if (incident.blocksStale) {
                        incident.underSinceTick = -1;
                    } else if (!incident.chunkUnloaded) {
                        if (incident.count() > limit) {
                            incident.underSinceTick = -1;
                        } else if (incident.underSinceTick < 0) {
                            incident.underSinceTick = tick;
                        }
                    }
                    next.open.computeIfAbsent(incident.dimension(), d -> new Long2ObjectOpenHashMap<>())
                            .computeIfAbsent(incident.chunk(), c -> new Incident[newRules.size()])[index] = incident;
                }
            }
            next.incidents.add(incident);
        }
        next.dropClosedPastKeep();
        return next;
    }

    /** Closes the incidents whose chunk stayed at or under the limit long enough. */
    public void tick(long tick, Consumer<Incident> closed) {
        for (Incident incident : incidents) {
            if (incident.open() && incident.underSinceTick >= 0 && tick - incident.underSinceTick >= closeAfterTicks) {
                incident.close(tick);
                forget(incident);
                closed.accept(incident);
            }
        }
        dropClosedPastKeep();
    }

    /** The open incident of a rule in a chunk, or null. */
    public Incident openIncident(String dimension, long chunk, int rule) {
        Incident[] byRule = openIn(dimension, chunk);
        return rule < byRule.length ? byRule[rule] : null;
    }

    /** The incident with this id, or null when it never existed or was dropped. */
    public Incident get(int id) {
        for (Incident incident : incidents) {
            if (incident.id() == id) {
                return incident;
            }
        }
        return null;
    }

    /** The kept incidents, newest first. */
    public List<Incident> newestFirst() {
        List<Incident> out = new ArrayList<>(incidents);
        Collections.reverse(out);
        return out;
    }

    public int openCount() {
        int count = 0;
        for (Incident incident : incidents) {
            if (incident.open()) {
                count++;
            }
        }
        return count;
    }

    private void dropClosedPastKeep() {
        for (int i = 0; i < incidents.size() && incidents.size() > keep; ) {
            if (incidents.get(i).open()) {
                i++;
            } else {
                incidents.remove(i);
            }
        }
    }

    private void forget(Incident incident) {
        Long2ObjectOpenHashMap<Incident[]> chunks = open.get(incident.dimension());
        Incident[] byRule = chunks.get(incident.chunk());
        byRule[incident.rule()] = null;
        for (Incident other : byRule) {
            if (other != null) {
                return;
            }
        }
        chunks.remove(incident.chunk());
    }
}
