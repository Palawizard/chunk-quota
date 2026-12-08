package fr.palawi.chunkquota.mc;

import fr.palawi.chunkquota.core.count.EntityAddTracker;

/** The tracker shared by the hooks around entity adds; they all run on the server thread. */
public final class EntityAdds {
    public static final EntityAddTracker TRACKER = new EntityAddTracker();

    private EntityAdds() {}
}
