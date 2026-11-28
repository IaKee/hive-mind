package net.iakee.hivemind.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.HiveMindAlphaItemRenderState;
import net.iakee.hivemind.client.HiveMindItemAlphaContext;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(GuiItemRenderState.class)
public class GuiItemRenderStateMixin implements HiveMindAlphaItemRenderState {
    @Unique
    private float hivemind$alpha = 1.0F;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void hivemind$captureAlpha(CallbackInfo ci) {
        this.hivemind$alpha = HiveMindItemAlphaContext.getCurrentAlpha();
    }

    @Override
    public float hivemind$getAlpha() {
        return this.hivemind$alpha;
    }
}
