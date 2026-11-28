package net.iakee.hivemind.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import net.iakee.hivemind.effect.HiveMindMobEffects;
import net.iakee.hivemind.core.HiveFoodDataAccess;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.core.HivePlayerProgressAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class PlayerMixin implements HiveFoodDataAccess, HivePlayerProgressAccess {
    @Shadow
    protected FoodData foodData;

    @Shadow
    protected int enchantmentSeed;

    @Shadow
    private int sleepCounter;

    @Override
    public void hivemind$setFoodData(FoodData foodData) {
        this.foodData = foodData;
    }

    @Override
    public FoodData hivemind$getFoodData() {
        return this.foodData;
    }

    @Override
    public int hivemind$getEnchantmentSeed() {
        return this.enchantmentSeed;
    }

    @Override
    public void hivemind$setEnchantmentSeed(int seed) {
        this.enchantmentSeed = seed;
    }

    @Override
    public void hivemind$setSleepCounter(int sleepCounter) {
        this.sleepCounter = sleepCounter;
    }

    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float hivemind$scaleExhaustionByPartySize(float amount) {
        if ((Object) this instanceof ServerPlayer serverPlayer) {
            return HiveMindManager.scaleFoodExhaustion(serverPlayer, amount);
        }
        return amount;
    }

    @Inject(method = "actuallyHurt", at = @At("HEAD"))
    private void hivemind$capturePreHurtAbsorption(
        ServerLevel level,
        DamageSource source,
        float amount,
        CallbackInfo ci,
        @Share("hivemindPreHurtAbsorb") LocalFloatRef preAbsorb,
        @Share("hivemindHurtApplied") LocalBooleanRef hurtApplied
    ) {
        preAbsorb.set(((Player) (Object) this).getAbsorptionAmount());
        hurtApplied.set(false);
    }

    @Inject(
        method = "actuallyHurt",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setAbsorptionAmount(F)V",
            shift = At.Shift.AFTER
        )
    )
    private void hivemind$markHurtApplied(
        ServerLevel level,
        DamageSource source,
        float amount,
        CallbackInfo ci,
        @Share("hivemindHurtApplied") LocalBooleanRef hurtApplied
    ) {
        hurtApplied.set(true);
    }

    @Inject(method = "actuallyHurt", at = @At("RETURN"))
    private void hivemind$onActuallyHurt(
        ServerLevel level,
        DamageSource source,
        float amount,
        CallbackInfo ci,
        @Local(argsOnly = true) float healthDamage,
        @Share("hivemindPreHurtAbsorb") LocalFloatRef preAbsorb,
        @Share("hivemindHurtApplied") LocalBooleanRef hurtApplied
    ) {
        if (hurtApplied.get() && (Object) this instanceof ServerPlayer serverPlayer) {
            float absorbed = Math.max(0.0F, preAbsorb.get() - serverPlayer.getAbsorptionAmount());
            HiveMindManager.onPlayerActuallyHurt(serverPlayer, source, healthDamage + absorbed);
        }
    }

    @Inject(method = "dropEquipment", at = @At("HEAD"), cancellable = true)
    private void hivemind$preserveInventoryForCreativeSurvivor(ServerLevel level, CallbackInfo ci) {
        if (HiveMindManager.shouldSuppressDeathInventoryDrop((Player) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "getDestroySpeed", at = @At("RETURN"), cancellable = true)
    private void hivemind$applyReplicatedDigSpeedModifiers(BlockState state, CallbackInfoReturnable<Float> cir) {
        Player self = (Player) (Object) this;
        float speed = cir.getReturnValueF();
        boolean changed = false;

        if (!MobEffectUtil.hasDigSpeed(self) && self.hasEffect(HiveMindMobEffects.CONDUIT_ECHO)) {
            MobEffectInstance conduitEcho = self.getEffect(HiveMindMobEffects.CONDUIT_ECHO);
            if (conduitEcho != null) {
                float factor = (float) HiveMindManager.getEffectiveReplicatedEffectFactor(self);
                if (factor > 0.0F) {
                    speed *= 1.0F + (conduitEcho.getAmplifier() + 1) * 0.2F * factor;
                    changed = true;
                }
            }
        }

        if (self.hasEffect(HiveMindMobEffects.NIMBLE_HANDS)) {
            MobEffectInstance nimble = self.getEffect(HiveMindMobEffects.NIMBLE_HANDS);
            if (nimble != null) {
                float coarseBonus = MobEffectUtil.hasDigSpeed(self)
                    ? (MobEffectUtil.getDigSpeedAmplification(self) + 1) * 0.2F
                    : 0.0F;
                float fineBonus = (nimble.getAmplifier() + 1) * (0.2F / HiveMindMobEffects.FINE_SUBDIVISIONS);
                speed *= (1.0F + coarseBonus + fineBonus) / (1.0F + coarseBonus);
                changed = true;
            }
        }

        if (self.hasEffect(HiveMindMobEffects.WEARY_HANDS)) {
            MobEffectInstance weary = self.getEffect(HiveMindMobEffects.WEARY_HANDS);
            if (weary != null) {
                double fractionalLevels = (weary.getAmplifier() + 1) / (double) HiveMindMobEffects.FINE_SUBDIVISIONS;
                speed *= (float) Math.pow(0.3D, fractionalLevels);
                changed = true;
            }
        }

        if (changed) {
            cir.setReturnValue(speed);
        }
    }

    @Inject(method = "getProjectile", at = @At("HEAD"), cancellable = true)
    private void hivemind$useReservedProjectile(ItemStack heldWeapon, CallbackInfoReturnable<ItemStack> cir) {
        if ((Object) this instanceof ServerPlayer serverPlayer) {
            ItemStack reserved = HiveMindManager.getReservedProjectile(serverPlayer, heldWeapon);
            if (!reserved.isEmpty()) {
                cir.setReturnValue(reserved);
            }
        }
    }
}
