package net.iakee.hivemind.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.HiveMindTranslucentRenderStateAccess;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Environment(EnvType.CLIENT)
@Mixin(LivingEntityRenderState.class)
public class LivingEntityRenderStateMixin implements HiveMindTranslucentRenderStateAccess {
    @Unique
    private boolean hivemind$translucent = false;

    @Unique
    private float hivemind$translucentAlpha = 1.0F;

    @Override
    public boolean hivemind$isTranslucent() {
        return this.hivemind$translucent;
    }

    @Override
    public float hivemind$getTranslucentAlpha() {
        return this.hivemind$translucentAlpha;
    }

    @Override
    public void hivemind$setTranslucent(boolean translucent, float alpha) {
        this.hivemind$translucent = translucent;
        this.hivemind$translucentAlpha = alpha;
    }
}
