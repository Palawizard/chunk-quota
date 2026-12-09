package fr.palawi.chunkquota.mixin;

import fr.palawi.chunkquota.mc.EntityAdds;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.execution.ExecutionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the entity adds made while a command runs: every command (player, console, command block,
 * datapack function) goes through {@code executeCommandInContext} in 1.21.1.
 */
@Mixin(Commands.class)
abstract class CommandExecutionMixin {
    @Inject(method = "executeCommandInContext", at = @At("HEAD"))
    private static void chunkquota$enterCommand(
            CommandSourceStack source, Consumer<ExecutionContext<CommandSourceStack>> command, CallbackInfo ci) {
        EntityAdds.TRACKER.enterCommand();
    }

    @Inject(method = "executeCommandInContext", at = @At("RETURN"))
    private static void chunkquota$exitCommand(
            CommandSourceStack source, Consumer<ExecutionContext<CommandSourceStack>> command, CallbackInfo ci) {
        EntityAdds.TRACKER.exitCommand();
    }
}
