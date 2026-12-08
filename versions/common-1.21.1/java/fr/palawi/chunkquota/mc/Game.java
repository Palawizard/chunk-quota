package fr.palawi.chunkquota.mc;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/** Calls whose signature changes between Minecraft versions; one copy per version. */
public final class Game {
    private Game() {}

    public static boolean allowed(CommandSourceStack source, int level) {
        return source.hasPermission(level);
    }

    /** A resource id already checked by the config ({@code namespace:path}). */
    public static ResourceLocation id(String id) {
        return ResourceLocation.parse(id);
    }

    public static String dimensionId(Level level) {
        return level.dimension().location().toString();
    }
}
