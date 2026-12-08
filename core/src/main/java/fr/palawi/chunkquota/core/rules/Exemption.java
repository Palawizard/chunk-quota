package fr.palawi.chunkquota.core.rules;

/**
 * Why an entity is never counted and never removed (RULE-02), or {@link #NONE}. Naming, taming,
 * leashing and mounting fire no add or remove event, so the band asks again at each recount and
 * before each removal.
 */
public enum Exemption {
    NONE,
    /** Players, dropped items, experience orbs and projectiles. */
    NEVER_COUNTED,
    CUSTOM_NAME,
    TAMED,
    LEASHED,
    PLAYER_PASSENGER;

    /**
     * The first reason that holds, in declaration order.
     *
     * @param neverCounted a player, a dropped item, an experience orb or a projectile
     * @param tamedWithOwner tamed and with an owner
     */
    public static Exemption of(
            boolean neverCounted,
            boolean customName,
            boolean tamedWithOwner,
            boolean leashed,
            boolean playerPassenger) {
        if (neverCounted) {
            return NEVER_COUNTED;
        }
        if (customName) {
            return CUSTOM_NAME;
        }
        if (tamedWithOwner) {
            return TAMED;
        }
        if (leashed) {
            return LEASHED;
        }
        return playerPassenger ? PLAYER_PASSENGER : NONE;
    }

    public boolean exempt() {
        return this != NONE;
    }
}
