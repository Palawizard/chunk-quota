package fr.palawi.chunkquota.mc;

import net.minecraft.world.item.ItemStack;

/**
 * Gives back a spawn egg whose mob was refused (DENY-01): the game uses up the egg once it has made
 * the mob, even when the level refuses to add it. The hooks around each use of an egg call {@link
 * #start} and then {@link #end}, or {@link #endBeforeUse} when the egg is taken after the spawn; a
 * refusal in between marks the use. Server thread only.
 */
public final class SpawnEggRefund {
    private static ItemStack egg;
    private static int countBefore;
    private static boolean refused;

    private SpawnEggRefund() {}

    public static void start(ItemStack stack) {
        egg = stack;
        countBefore = stack.getCount();
        refused = false;
    }

    static void refused() {
        refused = egg != null;
    }

    /**
     * For a use that takes the egg after the spawn (a dispenser): adds back the one it is about to
     * take when its mob was refused.
     */
    public static void endBeforeUse() {
        if (refused) {
            egg.grow(1);
        }
        egg = null;
        refused = false;
    }

    /** Puts back what the use took from the egg when its mob was refused. */
    public static void end() {
        if (refused && egg.getCount() < countBefore) {
            egg.setCount(countBefore);
        }
        egg = null;
        refused = false;
    }
}
