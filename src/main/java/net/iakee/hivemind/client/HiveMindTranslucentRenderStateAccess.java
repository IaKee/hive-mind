package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Duck interface on {@link net.minecraft.client.renderer.entity.state.LivingEntityRenderState}
 * carrying partial-affinity translucency visual state.
 */
@Environment(EnvType.CLIENT)
public interface HiveMindTranslucentRenderStateAccess {
    boolean hivemind$isTranslucent();

    float hivemind$getTranslucentAlpha();

    void hivemind$setTranslucent(boolean translucent, float alpha);
}
