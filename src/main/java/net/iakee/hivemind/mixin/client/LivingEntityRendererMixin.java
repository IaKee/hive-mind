package net.iakee.hivemind.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientGroundSleepState;
import net.iakee.hivemind.client.HiveMindTranslucentRenderStateAccess;
import net.iakee.hivemind.effect.HiveMindMobEffects;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Environment(EnvType.CLIENT)
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {
    @Shadow
    public abstract Identifier getTextureLocation(S state);

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void hivemind$extractTranslucencyState(T entity, S state, float partialTicks, CallbackInfo ci) {
        HiveMindTranslucentRenderStateAccess access = (HiveMindTranslucentRenderStateAccess) state;
        boolean translucent = !state.isInvisible
            && entity instanceof Player player
            && (player.hasEffect(HiveMindMobEffects.TRANSLUCENCY) || ClientBondState.isPlayerTranslucent(player.getUUID()));
        if (translucent) {
            float factor = ClientBondState.getEffectiveEffectsFactor();
            float alpha = Mth.clamp(Mth.lerp(factor, 1.0F, 0.15F), 0.15F, 1.0F);
            access.hivemind$setTranslucent(alpha < 0.99F, alpha);
        } else {
            access.hivemind$setTranslucent(false, 1.0F);
        }
        if (state.bedOrientation == null && entity.isSleeping()) {
            Direction groundDir = ClientGroundSleepState.getOrientation(entity.getId());
            if (groundDir != null) {
                state.bedOrientation = groundDir;
                state.eyeHeight = entity.getEyeHeight(Pose.STANDING);
            }
        }
    }

    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void hivemind$useTranslucentRenderType(
        S state,
        boolean isBodyVisible,
        boolean forceTransparent,
        boolean appearGlowing,
        CallbackInfoReturnable<@Nullable RenderType> cir
    ) {
        HiveMindTranslucentRenderStateAccess access = (HiveMindTranslucentRenderStateAccess) state;
        if (isBodyVisible && !forceTransparent && access.hivemind$isTranslucent()) {
            cir.setReturnValue(RenderTypes.entityTranslucentCull(this.getTextureLocation(state)));
        }
    }

    @Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
    private void hivemind$applyTranslucentTint(S state, CallbackInfoReturnable<Integer> cir) {
        HiveMindTranslucentRenderStateAccess access = (HiveMindTranslucentRenderStateAccess) state;
        if (access.hivemind$isTranslucent()) {
            int alphaByte = Mth.clamp(Math.round(access.hivemind$getTranslucentAlpha() * 255.0F), 20, 255);
            int translucentTint = ARGB.color(alphaByte, 255, 255, 255);
            cir.setReturnValue(ARGB.multiply(cir.getReturnValueI(), translucentTint));
        }
    }
}
