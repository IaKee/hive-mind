package net.iakee.hivemind.core.service;

import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Manages shared vitals synchronization across hive members: health, absorption,
 * affinity-scaled healing with fractional remainders, weighted hunger/exhaustion ticks,
 * peaceful regeneration election, and HUD food-feed broadcasts.
 *
 * <p><strong>Scope &amp; invariants:</strong> Uses {@code syncingHealth} and
 * {@code suppressAffinityVitalsCascade} to prevent feedback loops when syncing vitals.
 */
public final class SharedVitalsService {
    private final HiveMindContexts.SharedVitals ctx;

    public SharedVitalsService(HiveMindContexts.SharedVitals ctx) {
        this.ctx = ctx;
    }

    private HiveSettings settingsFor(ServerPlayer player) {
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        return hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
    }

    private HiveSettings settingsForHive(String hiveId) {
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        return hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
    }

    public float scaleFoodExhaustion(ServerPlayer player, float rawAmount) {
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return rawAmount;
        }
        float weight = settingsForHive(hiveId).hungerWeight();
        if (this.ctx.isApplyingUnscaledHungerEffect()) {
            return weight * rawAmount;
        }
        int denominator = this.ctx.getHungerScaleDenominator(hiveId);
        return (weight * rawAmount) / (float) denominator;
    }

    public boolean shouldTickFood(ServerPlayer player) {
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return true;
        }
        if (player.isDeadOrDying() || player.isCreative() || player.isSpectator() || player.getAbilities().invulnerable) {
            return false;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return true;
        }
        return hive.tryClaimFoodTick(this.ctx.server().overworld().getGameTime());
    }

    public boolean isPrimaryPeacefulRegenMember(ServerPlayer player) {
        if (!this.ctx.isAttached(player) || player.isDeadOrDying()) {
            return false;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return true;
        }
        List<ServerPlayer> alive = this.ctx.getAliveMembers(hiveId);
        if (alive.isEmpty()) {
            return false;
        }
        List<ServerPlayer> vitalTargets = new ArrayList<>();
        for (ServerPlayer member : alive) {
            if (this.ctx.isVitalHazardTarget(member)) {
                vitalTargets.add(member);
            }
        }
        List<ServerPlayer> pool = vitalTargets.isEmpty() ? alive : vitalTargets;
        ServerPlayer chosen = null;
        for (ServerPlayer candidate : pool) {
            if (chosen == null || candidate.getUUID().compareTo(chosen.getUUID()) < 0) {
                chosen = candidate;
            }
        }
        return chosen == player;
    }

    public boolean shouldRunPeacefulRegen(ServerPlayer player) {
        if (!this.ctx.isAttached(player)) {
            return true;
        }
        if (player.isDeadOrDying()) {
            return false;
        }
        if (settingsFor(player).isFullAffinity()) {
            return isPrimaryPeacefulRegenMember(player);
        }
        return true;
    }

    public boolean beginPeacefulRegenTick(ServerPlayer player) {
        if (!this.ctx.isAttached(player) || settingsFor(player).isFullAffinity() || this.ctx.isSuppressAffinityVitalsCascade()) {
            return false;
        }
        this.ctx.setSuppressAffinityVitalsCascade(true);
        return true;
    }

    public void endPeacefulRegenTick(boolean restoreSuppress) {
        if (restoreSuppress) {
            this.ctx.setSuppressAffinityVitalsCascade(false);
        }
    }

    public boolean shouldApplyPeacefulFoodRegen(ServerPlayer player) {
        if (!this.ctx.isAttached(player)) {
            return true;
        }
        return isPrimaryPeacefulRegenMember(player);
    }

    public void onHealthChanged(LivingEntity entity) {
        if (this.ctx.isSyncingHealth()
            || this.ctx.isSyncingAffinityDamage()
            || this.ctx.isCascadingDeath()
            || !(entity instanceof ServerPlayer player)
            || !this.ctx.isAttached(player)) {
            return;
        }
        float newHealth = player.getHealth();
        if (newHealth <= 0.0F || player.isDeadOrDying()) {
            return;
        }

        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null || !hive.effectiveSettings().isFullAffinity() || Float.compare(hive.getHealth(), newHealth) == 0) {
            return;
        }

        hive.setHealth(newHealth);
        this.ctx.data().setDirty();

        this.ctx.setSyncingHealth(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == player) {
                    continue;
                }
                other.setHealth(Mth.clamp(newHealth, 0.01F, other.getMaxHealth()));
            }
        } finally {
            this.ctx.setSyncingHealth(false);
        }
    }

    public void onAbsorptionChanged(LivingEntity entity) {
        if (this.ctx.isSyncingHealth()
            || this.ctx.isSyncingAffinityDamage()
            || this.ctx.isCascadingDeath()
            || !(entity instanceof ServerPlayer player)
            || !this.ctx.isAttached(player)
            || player.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null || !hive.effectiveSettings().isFullAffinity()) {
            return;
        }

        float newAbsorption = player.getAbsorptionAmount();
        if (Float.compare(hive.getAbsorption(), newAbsorption) == 0) {
            return;
        }

        hive.setAbsorption(newAbsorption);
        this.ctx.data().setDirty();

        this.ctx.setSyncingHealth(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == player) {
                    continue;
                }
                other.setAbsorptionAmount(Mth.clamp(newAbsorption, 0.0F, other.getMaxAbsorption()));
            }
        } finally {
            this.ctx.setSyncingHealth(false);
        }
    }

    public void onPlayerHealed(LivingEntity entity, float healedAmount) {
        if (this.ctx.isSyncingHealth()
            || this.ctx.isSyncingAffinityDamage()
            || this.ctx.isSuppressAffinityVitalsCascade()
            || this.ctx.isCascadingDeath()
            || healedAmount <= 0.0F
            || !(entity instanceof ServerPlayer source)
            || !this.ctx.isAttached(source)
            || source.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        if (hiveId == null) {
            return;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null || hive.effectiveSettings().isFullAffinity()) {
            return;
        }
        double factor = hive.effectiveSettings().affinityFactorDouble();
        if (factor <= 0.0D) {
            return;
        }
        double sharedHeal = (double) healedAmount * factor;
        if (sharedHeal <= 0.0D) {
            return;
        }

        boolean dirty = false;
        this.ctx.setSyncingHealth(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == source || other.isCreative() || other.isSpectator() || other.getAbilities().invulnerable) {
                    continue;
                }
                double missingHealth = Math.max(0.0D, other.getMaxHealth() - other.getHealth());
                if (missingHealth <= 0.0D) {
                    if (hive.getHealRemainder(other.getUUID()) > 0.0D) {
                        hive.setHealRemainder(other.getUUID(), 0.0D);
                        dirty = true;
                    }
                    continue;
                }
                double totalHeal = hive.getHealRemainder(other.getUUID()) + sharedHeal;
                if (totalHeal + HiveMindContexts.FRACTIONAL_EPSILON < 1.0D
                    && totalHeal + HiveMindContexts.FRACTIONAL_EPSILON < missingHealth) {
                    hive.setHealRemainder(other.getUUID(), totalHeal);
                    dirty = true;
                    continue;
                }
                float appliedHeal = (float) (totalHeal < 1.0D && totalHeal + HiveMindContexts.FRACTIONAL_EPSILON >= 1.0D ? 1.0D : totalHeal);
                hive.setHealRemainder(other.getUUID(), 0.0D);
                dirty = true;
                float nextHealth = Math.min(other.getMaxHealth(), other.getHealth() + appliedHeal);
                if (nextHealth > other.getHealth()) {
                    other.setHealth(nextHealth);
                }
            }
        } finally {
            this.ctx.setSyncingHealth(false);
        }
        if (dirty) {
            this.ctx.data().setDirty();
        }
    }

    public void onPlayerConsumedFood(ServerPlayer eater, ItemStack foodItem, int recoveredFoodPoints) {
        if (this.ctx.isCascadingDeath() || foodItem.isEmpty() || !this.ctx.isAttached(eater)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(eater.getUUID());
        if (hiveId == null) {
            return;
        }
        String eaterName = eater.getGameProfile().name();
        ItemStack iconStack = foodItem.copyWithCount(1);
        int clampedRecovered = Math.max(0, recoveredFoodPoints);
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            HiveMindNetworking.sendFoodFeed(member, eaterName, iconStack, clampedRecovered);
        }
    }
}
