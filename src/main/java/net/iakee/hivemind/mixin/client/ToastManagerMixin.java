package net.iakee.hivemind.mixin.client;

import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(ToastManager.class)
public abstract class ToastManagerMixin {
    @Shadow
    @Final
    private List<?> visibleToasts;

    // Hive onboarding cards form a sequence; vanilla's multi-slot allocator would display later cards early.
    @Inject(method = "freeSlotCount", at = @At("HEAD"), cancellable = true)
    private void hivemind$limitToSingleVisibleToast(CallbackInfoReturnable<Integer> cir) {
        if (!this.visibleToasts.isEmpty()) {
            cir.setReturnValue(0);
        }
    }

    // Guard the second allocation path too, otherwise a wide toast can bypass freeSlotCount's queueing rule.
    @Inject(method = "findFreeSlotsIndex", at = @At("HEAD"), cancellable = true)
    private void hivemind$preventSimultaneousSlotAllocation(int requiredCount, CallbackInfoReturnable<Integer> cir) {
        if (!this.visibleToasts.isEmpty()) {
            cir.setReturnValue(-1);
        }
    }
}
