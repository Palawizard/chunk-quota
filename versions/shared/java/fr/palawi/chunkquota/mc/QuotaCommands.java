package fr.palawi.chunkquota.mc;

import com.mojang.brigadier.CommandDispatcher;
import fr.palawi.chunkquota.core.ModInfo;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** {@code /chunkquota}. Until the subcommands of the SPEC exist, it answers the mod version. */
public final class QuotaCommands {
    private static final int PERMISSION_LEVEL = 2;

    private QuotaCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ModInfo.MOD_ID)
                .requires(source -> Game.allowed(source, PERMISSION_LEVEL))
                .executes(context -> {
                    String line = ModInfo.versionLine(ChunkQuotaMod.version());
                    context.getSource().sendSuccess(() -> Component.literal(line), false);
                    return 1;
                }));
    }
}
