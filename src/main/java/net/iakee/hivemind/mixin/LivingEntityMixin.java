package net.iakee.hivemind.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.iakee.hivemind.effect.HiveMindMobEffects;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.OptionalInt;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin implements HiveLivingEntityAccess {
    @Shadow
    @Final
    protected EntityEquipment equipment;

    @Unique
    private boolean hivemind$tickingEffects = false;

    @Unique
    private boolean hivemind$groundSleeping = false;

    @Unique
    private @Nullable Direction hivemind$groundSleepOrientation = null;

    @Invoker("detectEquipmentUpdates")
    protected abstract void hivemind$invokeDetectEquipmentUpdates();

    @Invoker("decreaseAirSupply")
    protected abstract int hivemind$invokeDecreaseAirSupply(int currentSupply);

    @Invoker("checkTotemDeathProtection")
    protected abstract boolean hivemind$invokeCheckTotemDeathProtection(DamageSource source);

    @Invoker("updateGlowingStatus")
    protected abstract void hivemind$invokeUpdateGlowingStatus();

    @Shadow
    public abstract boolean hasEffect(Holder<MobEffect> effect);

    @Shadow
    public abstract @Nullable MobEffectInstance getEffect(Holder<MobEffect> effect);

    @Shadow
    public abstract float getArmorCoverPercentage();

    @Override
    public EntityEquipment hivemind$getEquipment() {
        return this.equipment;
    }

    @Override
    public void hivemind$detectEquipmentUpdates() {
        this.hivemind$invokeDetectEquipmentUpdates();
    }

    @Override
    public int hivemind$decreaseAirSupply(int currentSupply) {
        return this.hivemind$invokeDecreaseAirSupply(currentSupply);
    }

    @Override
    public boolean hivemind$checkTotemDeathProtection(DamageSource source) {
        return this.hivemind$invokeCheckTotemDeathProtection(source);
    }

    @Override
    public void hivemind$setGroundSleeping(boolean groundSleeping, @Nullable Direction orientation) {
        this.hivemind$groundSleeping = groundSleeping;
        this.hivemind$groundSleepOrientation = groundSleeping ? orientation : null;
    }

    @Override
    public boolean hivemind$isGroundSleeping() {
        return this.hivemind$groundSleeping;
    }

    @Override
    public @Nullable Direction hivemind$getGroundSleepOrientation() {
        return this.hivemind$groundSleepOrientation;
    }

    @Inject(method = "checkBedExists", at = @At("HEAD"), cancellable = true)
    private void hivemind$allowGroundSleepWithoutBed(CallbackInfoReturnable<Boolean> cir) {
        if (this.hivemind$groundSleeping) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "setPosToBed(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
    private void hivemind$keepGroundSleepPosition(BlockPos bedPosition, CallbackInfoReturnable<Boolean> cir) {
        if (this.hivemind$groundSleeping) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
    private void hivemind$provideGroundSleepOrientation(CallbackInfoReturnable<@Nullable Direction> cir) {
        if (this.hivemind$groundSleeping && this.hivemind$groundSleepOrientation != null) {
            cir.setReturnValue(this.hivemind$groundSleepOrientation);
        }
    }

    @WrapOperation(
        method = "push(Lnet/minecraft/world/entity/Entity;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z"
        )
    )
    private boolean hivemind$allowPushingGroundSleeper(LivingEntity instance, Operation<Boolean> original) {
        if (this.hivemind$groundSleeping) {
            return false;
        }
        return original.call(instance);
    }

    @Inject(method = "stopSleeping", at = @At("HEAD"))
    private void hivemind$captureGroundSleepBeforeStop(
        CallbackInfo ci,
        @Share("hivemindWasGroundSleep") LocalBooleanRef wasGroundSleep
    ) {
        wasGroundSleep.set(this.hivemind$groundSleeping);
    }

    @Inject(method = "stopSleeping", at = @At("RETURN"))
    private void hivemind$clearGroundSleepAfterStop(
        CallbackInfo ci,
        @Share("hivemindWasGroundSleep") LocalBooleanRef wasGroundSleep
    ) {
        this.hivemind$groundSleeping = false;
        this.hivemind$groundSleepOrientation = null;
        if (wasGroundSleep.get()) {
            LivingEntity self = (LivingEntity) (Object) this;
            if (!self.level().isClientSide() && self instanceof ServerPlayer sp) {
                HiveMindNetworking.sendGroundSleepUpdate(sp, false, Direction.NORTH);
            }
        }
    }

    @Inject(method = "onEquippedItemBroken", at = @At("TAIL"))
    private void hivemind$propagateBrokenItemSound(ItemStack brokenItem, EquipmentSlot inSlot, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer sp) {
            HiveMindManager.onPlayerEquippedItemBroken(sp, brokenItem, inSlot);
        }
    }

    @Inject(method = "decreaseAirSupply", at = @At("HEAD"), cancellable = true)
    private void hivemind$sharedRespirationAirSupply(int currentSupply, CallbackInfoReturnable<Integer> cir) {
        OptionalInt adjusted = HiveMindManager.tryDecreaseAirSupplyWithGroupRespiration(
            (LivingEntity) (Object) this,
            currentSupply
        );
        if (adjusted.isPresent()) {
            cir.setReturnValue(adjusted.getAsInt());
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"), cancellable = true)
    private void hivemind$handleHiveTotem(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (cir.getReturnValueZ()) {
            HiveMindManager.onTotemActivated(self);
        } else if (HiveMindManager.tryActivateGroupTotem(self, source)) {
            cir.setReturnValue(true);
        }
    }

    @WrapWithCondition(
        method = "baseTick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setAirSupply(I)V"
        )
    )
    private boolean hivemind$suppressPerPlayerAirTick(LivingEntity instance, int supply) {
        return !HiveMindManager.isFullAffinityEnvironmentShared(instance);
    }

    @WrapOperation(
        method = "baseTick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"
        )
    )
    private boolean hivemind$suppressPerPlayerDrownDamage(
        LivingEntity instance,
        ServerLevel level,
        DamageSource source,
        float amount,
        Operation<Boolean> original
    ) {
        if (source.is(DamageTypeTags.IS_DROWNING) && HiveMindManager.isFullAffinityEnvironmentShared(instance)) {
            return false;
        }
        return original.call(instance, level, source, amount);
    }

    @WrapWithCondition(
        method = "aiStep",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setTicksFrozen(I)V"
        )
    )
    private boolean hivemind$suppressPerPlayerFreezeThaw(LivingEntity instance, int ticks) {
        return !HiveMindManager.isFullAffinityEnvironmentShared(instance);
    }

    @WrapOperation(
        method = "aiStep",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z"
        )
    )
    private boolean hivemind$suppressPerPlayerFreezeDamage(
        LivingEntity instance,
        ServerLevel level,
        DamageSource source,
        float amount,
        Operation<Boolean> original
    ) {
        if (source.is(DamageTypeTags.IS_FREEZING) && HiveMindManager.isFullAffinityEnvironmentShared(instance)) {
            return false;
        }
        return original.call(instance, level, source, amount);
    }

    @Inject(method = "heal", at = @At("HEAD"))
    private void hivemind$capturePreHeal(float amount, CallbackInfo ci, @Share("hivemindPreHealHealth") LocalFloatRef preHealth) {
        preHealth.set(((LivingEntity) (Object) this).getHealth());
    }

    @Inject(method = "heal", at = @At("RETURN"))
    private void hivemind$afterHeal(float amount, CallbackInfo ci, @Share("hivemindPreHealHealth") LocalFloatRef preHealth) {
        LivingEntity self = (LivingEntity) (Object) this;
        float healed = self.getHealth() - preHealth.get();
        if (healed > 0.0F) {
            HiveMindManager.onPlayerHealed(self, healed);
        }
    }

    @Inject(method = "setHealth", at = @At("TAIL"))
    private void hivemind$onSetHealth(float health, CallbackInfo ci) {
        HiveMindManager.onHealthChanged((LivingEntity) (Object) this);
    }

    @Inject(method = "setAbsorptionAmount", at = @At("TAIL"))
    private void hivemind$onSetAbsorptionAmount(float absorptionAmount, CallbackInfo ci) {
        HiveMindManager.onAbsorptionChanged((LivingEntity) (Object) this);
    }

    @Inject(method = "tickEffects", at = @At("HEAD"))
    private void hivemind$beginTickEffects(CallbackInfo ci) {
        this.hivemind$tickingEffects = true;
    }

    @Inject(method = "tickEffects", at = @At("RETURN"))
    private void hivemind$endTickEffects(CallbackInfo ci) {
        this.hivemind$tickingEffects = false;
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide() && self.hasEffect(HiveMindMobEffects.FAINT_GLOW)) {
            this.hivemind$invokeUpdateGlowingStatus();
        }
    }

    @Inject(method = "getVisibilityPercent", at = @At("RETURN"), cancellable = true)
    private void hivemind$applyTranslucencyVisibility(ServerLevel serverLevel, @Nullable Entity targetingEntity, CallbackInfoReturnable<Double> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.isInvisible() && self.hasEffect(HiveMindMobEffects.TRANSLUCENCY)) {
            double factor = HiveMindManager.getEffectiveReplicatedEffectFactor(self);
            if (factor > 0.0D) {
                float cover = Math.max(0.1F, this.getArmorCoverPercentage());
                double fullInvisFactor = 0.7D * cover;
                double translucencyFactor = 1.0D - factor * (1.0D - fullInvisFactor);
                cir.setReturnValue(Mth.clamp(cir.getReturnValueD() * translucencyFactor, 0.0D, 10.0D));
            }
        }
    }

    @Inject(method = "getEffectiveGravity", at = @At("RETURN"), cancellable = true)
    private void hivemind$applyCushionedFallGravity(CallbackInfoReturnable<Double> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.hasEffect(MobEffects.SLOW_FALLING)
            && self.getDeltaMovement().y <= 0.0D
            && (self.hasEffect(HiveMindMobEffects.CUSHIONED_FALL) || self.hasEffect(HiveMindMobEffects.PARTIAL_LEVITATION))) {
            double normal = cir.getReturnValueD();
            double factor = HiveMindManager.getEffectiveReplicatedEffectFactor(self);
            double slowTarget = Math.min(normal, 0.01D);
            cir.setReturnValue(Mth.lerp(factor, normal, slowTarget));
        }
    }

    @Inject(method = "calculateFallDamage", at = @At("RETURN"), cancellable = true)
    private void hivemind$reduceCushionedFallDamage(double fallDistance, float damageModifier, CallbackInfoReturnable<Integer> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.hasEffect(MobEffects.SLOW_FALLING)
            && (self.hasEffect(HiveMindMobEffects.CUSHIONED_FALL) || self.hasEffect(HiveMindMobEffects.PARTIAL_LEVITATION))) {
            int base = cir.getReturnValueI();
            if (base > 0) {
                double factor = HiveMindManager.getEffectiveReplicatedEffectFactor(self);
                cir.setReturnValue(Math.max(0, Mth.floor(base * (1.0D - factor))));
            }
        }
    }

    @WrapOperation(
        method = "travelInAir",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getEffectiveGravity()D"
        )
    )
    private double hivemind$applyPartialLevitationInAir(LivingEntity instance, Operation<Double> original) {
        double gravity = original.call(instance);
        MobEffectInstance partialLev = instance.getEffect(HiveMindMobEffects.PARTIAL_LEVITATION);
        if (partialLev != null && !instance.hasEffect(MobEffects.LEVITATION)) {
            double factor = HiveMindManager.getEffectiveReplicatedEffectFactor(instance);
            if (factor > 0.0D) {
                double liftStep = (0.05D * (partialLev.getAmplifier() + 1) - instance.getDeltaMovement().y) * 0.2D;
                double netDelta = Mth.lerp(factor, -gravity, liftStep);
                return -netDelta;
            }
        }
        return gravity;
    }

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"), cancellable = true)
    private void hivemind$applyEmberWardAndWardingAura(DamageSource damageSource, float damage, CallbackInfoReturnable<Float> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        float resolved = cir.getReturnValueF();
        boolean changed = false;
        if (!damageSource.is(DamageTypeTags.BYPASSES_EFFECTS)
            && !damageSource.is(DamageTypeTags.BYPASSES_RESISTANCE)
            && self.hasEffect(HiveMindMobEffects.WARDING_AURA)) {
            MobEffectInstance warding = self.getEffect(HiveMindMobEffects.WARDING_AURA);
            if (warding != null) {
                int coarseAbsorb = self.hasEffect(MobEffects.RESISTANCE)
                    ? (self.getEffect(MobEffects.RESISTANCE).getAmplifier() + 1) * 5
                    : 0;
                if (coarseAbsorb < 25) {
                    int fineAbsorb = warding.getAmplifier() + 1;
                    int totalAbsorb = Math.min(25, coarseAbsorb + fineAbsorb);
                    resolved = resolved * ((float) (25 - totalAbsorb) / (float) (25 - coarseAbsorb));
                    changed = true;
                }
            }
        }
        if (!damageSource.is(DamageTypeTags.BYPASSES_EFFECTS)
            && damageSource.is(DamageTypeTags.IS_FIRE)
            && !self.hasEffect(MobEffects.FIRE_RESISTANCE)
            && self.hasEffect(HiveMindMobEffects.EMBER_WARD)) {
            float factor = (float) HiveMindManager.getEffectiveReplicatedEffectFactor(self);
            if (factor > 0.0F) {
                resolved = Math.max(0.0F, resolved * (1.0F - factor));
                changed = true;
            }
        }
        if (changed) {
            cir.setReturnValue(resolved);
        }
    }

    @Inject(method = "getJumpBoostPower", at = @At("RETURN"), cancellable = true)
    private void hivemind$applySpringStepJumpBoost(CallbackInfoReturnable<Float> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.hasEffect(HiveMindMobEffects.SPRING_STEP)) {
            MobEffectInstance spring = self.getEffect(HiveMindMobEffects.SPRING_STEP);
            if (spring != null) {
                float extra = 0.02F * (spring.getAmplifier() + 1);
                cir.setReturnValue(cir.getReturnValueF() + extra);
            }
        }
    }

    @ModifyVariable(
        method = "travelInWater",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"
        ),
        ordinal = 0
    )
    private float hivemind$applyFluidGraceSwimBoost(float slowDown) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.hasEffect(MobEffects.DOLPHINS_GRACE) && self.hasEffect(HiveMindMobEffects.FLUID_GRACE)) {
            float factor = (float) HiveMindManager.getEffectiveReplicatedEffectFactor(self);
            if (factor > 0.0F) {
                return Mth.lerp(factor, slowDown, 0.96F);
            }
        }
        return slowDown;
    }

    @Inject(method = "isCurrentlyGlowing", at = @At("RETURN"), cancellable = true)
    private void hivemind$applyFaintGlowPulse(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide() && self.hasEffect(HiveMindMobEffects.FAINT_GLOW)) {
            double factor = HiveMindManager.getEffectiveReplicatedEffectFactor(self);
            if (factor > 0.0D) {
                int onTicks = Math.max(1, (int) Math.round(20.0D * factor));
                if (Math.floorMod(self.tickCount, 20) < onTicks) {
                    cir.setReturnValue(true);
                }
            }
        }
    }

    @Inject(method = "onEffectAdded", at = @At("TAIL"))
    private void hivemind$onEffectAdded(MobEffectInstance effect, @Nullable Entity source, CallbackInfo ci) {
        HiveMindManager.onEffectAddedOrUpdated((LivingEntity) (Object) this, effect, source);
    }

    @Inject(method = "onEffectUpdated", at = @At("TAIL"))
    private void hivemind$onEffectUpdated(MobEffectInstance effect, boolean doRefreshAttributes, @Nullable Entity source, CallbackInfo ci) {
        if (!doRefreshAttributes) {
            return;
        }
        if (this.hivemind$tickingEffects) {
            HiveMindManager.onEffectDowngraded((LivingEntity) (Object) this, effect);
            return;
        }
        HiveMindManager.onEffectAddedOrUpdated((LivingEntity) (Object) this, effect, source);
    }

    @Inject(method = "onEffectsRemoved", at = @At("TAIL"))
    private void hivemind$onEffectsRemoved(Collection<MobEffectInstance> effects, CallbackInfo ci) {
        HiveMindManager.onEffectsRemoved((LivingEntity) (Object) this, effects);
    }

    @Inject(
        method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V",
        at = @At("HEAD")
    )
    private void hivemind$capturePreKnockback(
        double power,
        double xd,
        double zd,
        DamageSource source,
        float damage,
        boolean comesFromEffect,
        CallbackInfo ci,
        @Share("hivemindPreVel") LocalRef<Vec3> preVel,
        @Share("hivemindRawPower") LocalDoubleRef rawPower
    ) {
        preVel.set(((LivingEntity) (Object) this).getDeltaMovement());
        rawPower.set(power);
    }

    @Inject(
        method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V",
            shift = At.Shift.AFTER
        )
    )
    private void hivemind$afterKnockback(
        double power,
        double xd,
        double zd,
        DamageSource source,
        float damage,
        boolean comesFromEffect,
        CallbackInfo ci,
        @Share("hivemindPreVel") LocalRef<Vec3> preVel,
        @Share("hivemindRawPower") LocalDoubleRef rawPower
    ) {
        LivingEntity self = (LivingEntity) (Object) this;
        Vec3 pre = preVel.get();
        if (pre == null) {
            return;
        }
        Vec3 post = self.getDeltaMovement();
        double appliedXd = pre.x / 2.0 - post.x;
        double appliedZd = pre.z / 2.0 - post.z;
        HiveMindManager.onPlayerKnockback(self, rawPower.get(), appliedXd, appliedZd, source, damage, comesFromEffect);
    }

    @Inject(method = "canAttack", at = @At("HEAD"), cancellable = true)
    private void hivemind$preventFriendlyPetAttack(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (HiveMindManager.shouldPreventPetAttack((LivingEntity) (Object) this, target)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
        method = "hurtServer",
        at = @At(
            value = "INVOKE",
            target = "Ljava/lang/Float;isNaN(F)Z"
        ),
        cancellable = true
    )
    private void hivemind$suppressDuplicateHazardHurt(
        ServerLevel level,
        DamageSource source,
        float damage,
        CallbackInfoReturnable<Boolean> cir,
        @Share("hivemindPreCooldownHazardDamage") LocalFloatRef preCooldownDamage,
        @Share("hivemindHazardCandidate") LocalBooleanRef hazardCandidate
    ) {
        preCooldownDamage.set(damage);
        hazardCandidate.set(true);
        if (HiveMindManager.shouldSuppressDuplicateHazardHurt((LivingEntity) (Object) this, source, damage)) {
            hazardCandidate.set(false);
            cir.setReturnValue(false);
        }
    }

    @ModifyVariable(
        method = "hurtServer",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/entity/LivingEntity;damageCooldownTime:I",
            opcode = Opcodes.GETFIELD
        ),
        argsOnly = true
    )
    private float hivemind$adjustHazardHurtDamage(float damage, ServerLevel level, DamageSource source) {
        return HiveMindManager.adjustHazardDamage((LivingEntity) (Object) this, source, damage);
    }

    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void hivemind$recordHazardHurt(
        ServerLevel level,
        DamageSource source,
        float damage,
        CallbackInfoReturnable<Boolean> cir,
        @Share("hivemindPreCooldownHazardDamage") LocalFloatRef preCooldownDamage,
        @Share("hivemindHazardCandidate") LocalBooleanRef hazardCandidate
    ) {
        if (cir.getReturnValueZ() && hazardCandidate.get()) {
            HiveMindManager.recordHazardHurtIfApplicable((LivingEntity) (Object) this, source, preCooldownDamage.get());
        }
    }

    @WrapOperation(
        method = "dropExperience",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"
        )
    )
    private void hivemind$redirectDeathExperience(
        ServerLevel level,
        Vec3 pos,
        int amount,
        Operation<Void> original
    ) {
        if ((Object) this instanceof ServerPlayer player) {
            ServerPlayer dropTarget = HiveMindManager.resolveDeathLootTarget(player);
            if (dropTarget != null && dropTarget != player) {
                original.call(dropTarget.level(), dropTarget.position(), amount);
                return;
            }
        }
        original.call(level, pos, amount);
    }

    @Inject(
        method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void hivemind$redirectDeathContainerCloseDrop(
        ItemStack itemStack,
        boolean thrownFromHand,
        Prediction prediction,
        CallbackInfoReturnable<@Nullable ItemEntity> cir
    ) {
        if (itemStack.isEmpty()) {
            return;
        }
        ServerPlayer dropTarget = HiveMindManager.resolveContainerCloseDropTarget((LivingEntity) (Object) this);
        if (dropTarget == null || dropTarget == (Object) this) {
            return;
        }
        ItemEntity drop = dropTarget.createItemStackToDrop(itemStack, true, thrownFromHand);
        if (drop != null) {
            dropTarget.level().addFreshEntity(drop);
        }
        cir.setReturnValue(drop);
    }

    @Inject(method = "startUsingItem", at = @At("TAIL"))
    private void hivemind$afterStartUsingItem(InteractionHand hand, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide() && self instanceof ServerPlayer player && self.isUsingItem()) {
            HiveMindManager.onPlayerStartUsingItem(player, hand, self.getUseItem());
        }
    }

    @Inject(method = "stopUsingItem", at = @At("HEAD"))
    private void hivemind$beforeStopUsingItem(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide() && self instanceof ServerPlayer player) {
            HiveMindManager.onPlayerStopUsingItem(player);
        }
    }

    @Inject(method = "stopUsingItem", at = @At("RETURN"))
    private void hivemind$afterStopUsingItem(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide() && self instanceof ServerPlayer player) {
            HiveMindManager.onAfterPlayerStopUsingItem(player);
        }
    }

    @Inject(method = "completeUsingItem", at = @At("RETURN"))
    private void hivemind$afterCompleteUsingItem(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide() && self instanceof ServerPlayer player) {
            HiveMindManager.broadcastInventoryChanges(player);
        }
    }
}
