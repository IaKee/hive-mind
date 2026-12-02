package net.iakee.hivemind.mixin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.iakee.hivemind.command.HiveMindCommand;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.HelpCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

/**
 * Replaces vanilla Brigadier's raw {@code /help hivemind} usage dump with Hive Mind's
 * human-readable command descriptions.
 */
@Mixin(HelpCommand.class)
public abstract class HelpCommandMixin {
    @Inject(method = "lambda$register$2", at = @At("HEAD"), cancellable = true)
    private static void hivemind$showCustomHelp(
        CommandDispatcher<CommandSourceStack> dispatcher,
        CommandContext<CommandSourceStack> context,
        CallbackInfoReturnable<Integer> cir
    ) {
        String raw = StringArgumentType.getString(context, "command").trim().toLowerCase(Locale.ROOT);
        if (("hivemind".equals(raw) || raw.startsWith("hivemind "))
            && HiveMindCommand.canUseCommands(context.getSource())) {
            cir.setReturnValue(HiveMindCommand.executeHelp(context));
        }
    }
}
