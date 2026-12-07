package fr.palawi.chunkquota.mixin;

import com.mojang.brigadier.CommandDispatcher;
import fr.palawi.chunkquota.mc.QuotaCommands;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers {@code /chunkquota} wherever the game builds its command tree, on every loader:
 * Fabric has no command event without Fabric API, and Forge and NeoForge fire theirs from this
 * same constructor.
 */
@Mixin(Commands.class)
abstract class CommandsMixin {
    @Shadow
    @Final
    private CommandDispatcher<CommandSourceStack> dispatcher;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void chunkquota$register(
            Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo ci) {
        QuotaCommands.register(dispatcher);
    }
}
