package fr.palawi.chunkquota.mc;

import net.minecraft.commands.CommandSourceStack;

/** Calls whose signature changes between Minecraft versions; one copy per version. */
public final class Game {
    private Game() {}

    public static boolean allowed(CommandSourceStack source, int level) {
        return source.hasPermission(level);
    }
}
