package fr.palawi.chunkquota.core.incident;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The incidents opened without a position (CNT-04), waiting for the band to find the first block
 * or entity of their rule in their own chunk. Server thread only.
 */
public final class UnplacedIncidents {
    private final List<Incident> waiting = new ArrayList<>();

    public void add(Incident incident) {
        waiting.add(incident);
    }

    public boolean isEmpty() {
        return waiting.isEmpty();
    }

    /** Removes and gives the incidents of one chunk, oldest first. */
    public List<Incident> take(String dimension, long chunk) {
        List<Incident> taken = new ArrayList<>();
        Iterator<Incident> it = waiting.iterator();
        while (it.hasNext()) {
            Incident incident = it.next();
            if (incident.chunk() == chunk && incident.dimension().equals(dimension)) {
                taken.add(incident);
                it.remove();
            }
        }
        return taken;
    }

    /** Removes and gives every incident, oldest first. */
    public List<Incident> takeAll() {
        List<Incident> taken = new ArrayList<>(waiting);
        waiting.clear();
        return taken;
    }

    /** Drops the incidents closed before they were placed (a reload closes some). */
    public void dropClosed() {
        waiting.removeIf(incident -> !incident.open());
    }
}
