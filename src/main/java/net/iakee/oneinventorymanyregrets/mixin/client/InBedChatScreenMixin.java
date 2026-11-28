package net.iakee.oneinventorymanyregrets.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.oneinventorymanyregrets.client.ClientGroundSleepState;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(InBedChatScreen.class)
public abstract class InBedChatScreenMixin extends ChatScreen {
    protected InBedChatScreenMixin(String initial, boolean isDraft) {
        super(initial, isDraft);
    }

    @Inject(method = "onPlayerWokeUp", at = @At("HEAD"), cancellable = true)
    private void oimr$ignoreMovementKeysOnWakeUp(CallbackInfo ci) {
        if (!this.isDraft && this.input != null && ClientGroundSleepState.shouldIgnoreWakeUpChatText(this.input.getValue())) {
            this.exitReason = ChatScreen.ExitReason.DONE;
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(null);
            }
            ci.cancel();
        }
    }
}
