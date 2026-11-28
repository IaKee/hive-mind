package net.iakee.hivemind.core.service;

import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveTickState;
import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Coordinates combat/environmental damage propagation across a hive: 1x multi-member hazard
 * cap windows (lava, drowning, DoTs), affinity-scaled fractional damage remainders,
 * damage-source attribution for death messages, hurt feedback, and shared knockback.
 *
 * <p><strong>Scope &amp; invariants:</strong> Uses {@code syncingAffinityDamage} and
 * {@code syncingKnockback} guards to avoid recursive damage/velocity propagation.
 */
public final class DamageAndKnockbackService {
    private final HiveMindContexts.DamageAndKnockback ctx;

    public DamageAndKnockbackService(HiveMindContexts.DamageAndKnockback ctx) {
        this.ctx = ctx;
    }

    private HiveSettings settingsForHive(String hiveId) {
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        return hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
    }

    private static boolean isSharedEnvFireSource(DamageSource source) {
        return source.is(DamageTypes.IN_FIRE)
            || source.is(DamageTypes.ON_FIRE)
            || source.is(DamageTypes.CAMPFIRE)
            || source.is(DamageTypes.HOT_FLOOR)
            || source.is(DamageTypes.SULFUR_CUBE_HOT);
    }

    private HiveTickState.@Nullable HazardCapCategory resolveCappedHazardCategory(HiveSettings settings, DamageSource source) {
        if (source.is(DamageTypes.LAVA)) {
            return settings.isLavaDamageCapped1x() ? HiveTickState.HazardCapCategory.LAVA : null;
        }
        if (source.is(DamageTypes.DROWN)) {
            return settings.isUnderwaterBreathCapped1x() ? HiveTickState.HazardCapCategory.DROWN : null;
        }
        if (!settings.isDotDamageCapped1x()) {
            return null;
        }
        if (isSharedEnvFireSource(source)) {
            return HiveTickState.HazardCapCategory.FIRE;
        }
        if (source.is(DamageTypes.FREEZE)) {
            return HiveTickState.HazardCapCategory.FREEZE;
        }
        if (source.is(DamageTypes.WITHER)) {
            return HiveTickState.HazardCapCategory.WITHER;
        }
        if (source.is(DamageTypes.CACTUS)) {
            return HiveTickState.HazardCapCategory.CACTUS;
        }
        if (source.is(DamageTypes.SWEET_BERRY_BUSH)) {
            return HiveTickState.HazardCapCategory.SWEET_BERRY_BUSH;
        }
        if (source.is(DamageTypes.DRAGON_BREATH)) {
            return HiveTickState.HazardCapCategory.DRAGON_BREATH;
        }
        Holder<MobEffect> activeDot = this.ctx.getActivePeriodicDotEffect();
        if (source.is(DamageTypes.MAGIC)
            && activeDot != null
            && activeDot.is(MobEffects.POISON)) {
            return HiveTickState.HazardCapCategory.POISON;
        }
        return null;
    }

    private static boolean isHazardWindowActive(HiveTickState.HazardWindowState window, long gameTime) {
        long elapsed = gameTime - window.getWindowStartTick();
        return elapsed >= 0L && elapsed < 10L;
    }

    public boolean shouldSuppressDuplicateHazardHurt(LivingEntity entity, DamageSource source, float damage) {
        if (this.ctx.isCascadingDeath()
            || this.ctx.isSyncingAffinityDamage()
            || !(entity instanceof ServerPlayer player)
            || !this.ctx.isAttached(player)) {
            return false;
        }
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        if (hive == null) {
            return false;
        }
        HiveSettings settings = hive.effectiveSettings();
        if (settings.affinity() <= 0) {
            return false;
        }
        HiveTickState.HazardCapCategory category = resolveCappedHazardCategory(settings, source);
        if (category == null) {
            return false;
        }
        HiveTickState.HazardWindowState window = hive.getHazardWindowIfPresent(category);
        if (window == null || !isHazardWindowActive(window, this.ctx.server().overworld().getGameTime())) {
            return false;
        }
        if (settings.isFullAffinity()) {
            return damage <= window.getMaxPreCooldownDamage();
        }
        if (!player.getUUID().equals(window.getPrimarySourcePlayer())) {
            float alreadyShared = window.getSharedDamageReceived(player.getUUID());
            return alreadyShared > 0.0F && damage <= alreadyShared + HiveMindContexts.FRACTIONAL_EPSILON;
        }
        return false;
    }

    public float adjustHazardDamage(LivingEntity entity, DamageSource source, float damage) {
        if (this.ctx.isCascadingDeath()
            || this.ctx.isSyncingAffinityDamage()
            || !(entity instanceof ServerPlayer player)
            || !this.ctx.isAttached(player)) {
            return damage;
        }
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        if (hive == null) {
            return damage;
        }
        HiveSettings settings = hive.effectiveSettings();
        if (settings.affinity() <= 0) {
            return damage;
        }
        HiveTickState.HazardCapCategory category = resolveCappedHazardCategory(settings, source);
        if (category == null) {
            return damage;
        }
        HiveTickState.HazardWindowState window = hive.getHazardWindowIfPresent(category);
        if (window == null || !isHazardWindowActive(window, this.ctx.server().overworld().getGameTime())) {
            return damage;
        }
        if (settings.isFullAffinity()) {
            if (damage > window.getMaxPreCooldownDamage()) {
                return damage - window.getMaxPreCooldownDamage();
            }
            return damage;
        }
        if (!player.getUUID().equals(window.getPrimarySourcePlayer())) {
            float alreadyShared = window.getSharedDamageReceived(player.getUUID());
            if (alreadyShared > 0.0F) {
                return Math.max(0.0F, damage - alreadyShared);
            }
        }
        return damage;
    }

    public void recordHazardHurtIfApplicable(LivingEntity entity, DamageSource source, float preCooldownDamage) {
        if (this.ctx.isCascadingDeath()
            || this.ctx.isSyncingAffinityDamage()
            || !(entity instanceof ServerPlayer player)
            || !this.ctx.isAttached(player)) {
            return;
        }
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        if (hive == null) {
            return;
        }
        HiveSettings settings = hive.effectiveSettings();
        if (settings.affinity() <= 0) {
            return;
        }
        HiveTickState.HazardCapCategory category = resolveCappedHazardCategory(settings, source);
        if (category == null) {
            return;
        }
        long gameTime = this.ctx.server().overworld().getGameTime();
        HiveTickState.HazardWindowState window = hive.getOrCreateHazardWindow(category);
        if (isHazardWindowActive(window, gameTime)) {
            if (settings.isFullAffinity() || player.getUUID().equals(window.getPrimarySourcePlayer())) {
                window.updateMaxPreCooldownDamage(preCooldownDamage);
            }
        } else {
            window.resetWindow(gameTime, preCooldownDamage, player.getUUID());
        }
    }

    public void onAfterDamage(LivingEntity entity, DamageSource source, float baseDamageTaken, float damageTaken, boolean blocked) {
        if (this.ctx.isCascadingDeath()
            || this.ctx.isSyncingAffinityDamage()
            || this.ctx.isSuppressAffinityVitalsCascade()
            || !(entity instanceof ServerPlayer victim)
            || !this.ctx.isAttached(victim)) {
            return;
        }
        if (damageTaken <= 0.0F || victim.isDeadOrDying()) {
            return;
        }

        String hiveId = this.ctx.getAttachedHiveId(victim.getUUID());
        if (hiveId == null || !settingsForHive(hiveId).isFullAffinity()) {
            return;
        }

        for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
            if (other == victim || other.isSpectator() || other.isCreative()) {
                continue;
            }
            if (other.isSleeping()) {
                other.stopSleeping();
            }
            other.hurtDuration = 10;
            other.hurtTime = 10;
            other.level().broadcastDamageEvent(other, source);
            other.level().playSound(
                null,
                other.getX(),
                other.getY(),
                other.getZ(),
                source.type().effects().sound(),
                other.getSoundSource(),
                1.0F,
                1.0F
            );
        }
    }

    public void onPlayerActuallyHurt(ServerPlayer victim, DamageSource source, float damageTaken) {
        if (this.ctx.isCascadingDeath()
            || this.ctx.isSyncingAffinityDamage()
            || this.ctx.isSuppressAffinityVitalsCascade()
            || this.ctx.isSyncingHealth()
            || damageTaken <= 0.0F
            || !this.ctx.isAttached(victim)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(victim.getUUID());
        if (hiveId == null) {
            return;
        }
        DamageIconType iconType = DamageIconType.fromDamageSource(source);
        String victimName = victim.getGameProfile().name();
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            HiveMindNetworking.sendDamageFeed(member, victimName, iconType, damageTaken);
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return;
        }
        HiveSettings settings = hive.effectiveSettings();
        if (settings.isFullAffinity()) {
            return;
        }
        if (source.is(DamageTypes.GENERIC_KILL) && damageTaken >= 10000.0F) {
            return;
        }
        double factor = settings.affinityFactorDouble();
        if (factor <= 0.0D) {
            return;
        }
        double sharedDamage = (double) damageTaken * factor;
        if (sharedDamage <= 0.0D) {
            return;
        }

        HiveTickState.HazardCapCategory cappedCategory = resolveCappedHazardCategory(settings, source);
        HiveTickState.HazardWindowState hazardWindow = null;
        if (cappedCategory != null) {
            long gameTime = this.ctx.server().overworld().getGameTime();
            hazardWindow = hive.getOrCreateHazardWindow(cappedCategory);
            if (isHazardWindowActive(hazardWindow, gameTime)) {
                if (!victim.getUUID().equals(hazardWindow.getPrimarySourcePlayer())) {
                    return;
                }
            } else {
                hazardWindow.resetWindow(gameTime, damageTaken, victim.getUUID());
            }
        }

        boolean dirty = false;
        this.ctx.setSyncingAffinityDamage(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == victim || other.isSpectator() || other.isCreative() || other.getAbilities().invulnerable) {
                    continue;
                }
                if (hazardWindow != null) {
                    hazardWindow.recordSharedDamageReceived(other.getUUID(), (float) sharedDamage);
                }
                double totalDamage = hive.getDamageRemainder(other.getUUID()) + sharedDamage;
                recordPendingDamageSource(other.getUUID(), source, sharedDamage);
                double effectiveHp = other.getHealth() + other.getAbsorptionAmount();
                if (totalDamage + HiveMindContexts.FRACTIONAL_EPSILON < 1.0D
                    && totalDamage + HiveMindContexts.FRACTIONAL_EPSILON < effectiveHp) {
                    hive.setDamageRemainder(other.getUUID(), totalDamage);
                    dirty = true;
                    continue;
                }

                float appliedDamage = (float) (totalDamage < 1.0D && totalDamage + HiveMindContexts.FRACTIONAL_EPSILON >= 1.0D ? 1.0D : totalDamage);
                hive.setDamageRemainder(other.getUUID(), 0.0D);
                dirty = true;
                DamageSource resolvedSource = resolvePendingDamageSource(other.getUUID(), source);

                if (other.isSleeping()) {
                    other.stopSleeping();
                }
                other.hurtDuration = 10;
                other.hurtTime = 10;
                other.level().broadcastDamageEvent(other, resolvedSource);
                other.level().playSound(
                    null,
                    other.getX(),
                    other.getY(),
                    other.getZ(),
                    resolvedSource.type().effects().sound(),
                    other.getSoundSource(),
                    1.0F,
                    1.0F
                );

                float absorption = other.getAbsorptionAmount();
                float absorbed = Math.min(absorption, appliedDamage);
                if (absorbed > 0.0F) {
                    other.setAbsorptionAmount(absorption - absorbed);
                }
                float remainingDamage = appliedDamage - absorbed;
                if (remainingDamage > 0.0F) {
                    float nextHealth = Math.max(0.0F, other.getHealth() - remainingDamage);
                    if (nextHealth <= 0.0F) {
                        if (((HiveLivingEntityAccess) other).hivemind$checkTotemDeathProtection(resolvedSource)) {
                            hive.clearPlayerVitalRemainders(other.getUUID());
                            continue;
                        }
                        hive.clearPlayerRemainders(other.getUUID());
                        Component deathMsg = this.ctx.deathCascade().buildAffinityDeathMessage(other, victim, resolvedSource);
                        this.ctx.pendingDeathMessages().put(other.getUUID(), deathMsg);
                        try {
                            other.setHealth(0.0F);
                            other.die(resolvedSource);
                        } finally {
                            this.ctx.pendingDeathMessages().remove(other.getUUID());
                        }
                    } else {
                        other.setHealth(nextHealth);
                    }
                }
            }
        } finally {
            this.ctx.setSyncingAffinityDamage(false);
        }
        if (dirty) {
            this.ctx.data().setDirty();
        }
    }

    public void onPlayerKnockback(
        LivingEntity entity,
        double rawPower,
        double appliedXd,
        double appliedZd,
        @Nullable DamageSource source,
        float damage,
        boolean comesFromEffect
    ) {
        if (this.ctx.isSyncingKnockback()
            || this.ctx.isCascadingDeath()
            || !(entity instanceof ServerPlayer victim)
            || !this.ctx.isAttached(victim)
            || victim.isDeadOrDying()) {
            return;
        }
        if (rawPower <= 0.0 || appliedXd * appliedXd + appliedZd * appliedZd <= 1.0E-12) {
            return;
        }

        String hiveId = this.ctx.getAttachedHiveId(victim.getUUID());
        if (hiveId == null) {
            return;
        }
        HiveSettings settings = settingsForHive(hiveId);
        if (!settings.sharedKnockback()) {
            return;
        }

        ServerPlayer attacker = null;
        if (source != null && source.getEntity() instanceof ServerPlayer sourcePlayer
            && sourcePlayer != victim
            && this.ctx.isAttached(sourcePlayer)
            && hiveId.equals(this.ctx.getAttachedHiveId(sourcePlayer.getUUID()))) {
            attacker = sourcePlayer;
        }

        float factor = settings.affinityFactor();
        if (factor <= 0.0F) {
            return;
        }
        double scaledPower = rawPower * factor;

        this.ctx.setSyncingKnockback(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == victim || other.isSpectator() || other.isCreative()) {
                    continue;
                }
                if (other == attacker) {
                    other.knockback(scaledPower, -appliedXd, -appliedZd, source, damage, comesFromEffect);
                } else {
                    other.knockback(scaledPower, appliedXd, appliedZd, source, damage, comesFromEffect);
                }
                other.syncVelocity = true;
            }
        } finally {
            this.ctx.setSyncingKnockback(false);
        }
    }

    public void onExplosionKnockback(ServerLevel level, Map<Player, Vec3> hitPlayers) {
        if (this.ctx.isSyncingKnockback()
            || this.ctx.isCascadingDeath()
            || hitPlayers.isEmpty()) {
            return;
        }

        Map<String, Vec3> hiveKnockbacks = new HashMap<>();
        for (Map.Entry<Player, Vec3> entry : hitPlayers.entrySet()) {
            if (!(entry.getKey() instanceof ServerPlayer victim) || !this.ctx.isAttached(victim) || victim.isDeadOrDying()) {
                continue;
            }
            Vec3 knockback = entry.getValue();
            if (knockback.lengthSqr() <= 1.0E-12) {
                continue;
            }
            String hiveId = this.ctx.getAttachedHiveId(victim.getUUID());
            if (hiveId != null) {
                hiveKnockbacks.putIfAbsent(hiveId, knockback);
            }
        }
        if (hiveKnockbacks.isEmpty()) {
            return;
        }

        this.ctx.setSyncingKnockback(true);
        try {
            for (Map.Entry<String, Vec3> entry : hiveKnockbacks.entrySet()) {
                HiveSettings settings = settingsForHive(entry.getKey());
                if (!settings.sharedKnockback()) {
                    continue;
                }
                float factor = settings.affinityFactor();
                if (factor <= 0.0F) {
                    continue;
                }
                Vec3 knockback = entry.getValue().scale(factor);
                for (ServerPlayer other : this.ctx.getAliveMembers(entry.getKey())) {
                    if (hitPlayers.containsKey(other) || other.isSpectator() || other.isCreative()) {
                        continue;
                    }
                    other.pushFromExplosion(knockback);
                    other.syncVelocity = true;
                }
            }
        } finally {
            this.ctx.setSyncingKnockback(false);
        }
    }

    private void recordPendingDamageSource(UUID recipientUuid, DamageSource source, double amount) {
        if (amount <= 0.0D) {
            return;
        }
        List<HiveMindContexts.PendingDamageContribution> list = this.ctx.pendingDamageSources()
            .computeIfAbsent(recipientUuid, ignored -> new ArrayList<>());
        for (int i = 0; i < list.size(); i++) {
            HiveMindContexts.PendingDamageContribution entry = list.get(i);
            if (sameDamageOrigin(entry.source(), source)) {
                list.set(i, new HiveMindContexts.PendingDamageContribution(source, entry.amount() + amount));
                return;
            }
        }
        list.add(new HiveMindContexts.PendingDamageContribution(source, amount));
    }

    private static boolean sameDamageOrigin(DamageSource a, DamageSource b) {
        return Objects.equals(a.typeHolder(), b.typeHolder())
            && a.getEntity() == b.getEntity()
            && a.getDirectEntity() == b.getDirectEntity();
    }

    private DamageSource resolvePendingDamageSource(UUID recipientUuid, DamageSource fallback) {
        List<HiveMindContexts.PendingDamageContribution> list = this.ctx.pendingDamageSources().remove(recipientUuid);
        if (list == null || list.isEmpty()) {
            return fallback;
        }
        HiveMindContexts.PendingDamageContribution best = list.getLast();
        for (HiveMindContexts.PendingDamageContribution entry : list) {
            if (entry.amount() > best.amount() + HiveMindContexts.FRACTIONAL_EPSILON) {
                best = entry;
            } else if (Math.abs(entry.amount() - best.amount()) <= HiveMindContexts.FRACTIONAL_EPSILON
                && entry.source().getEntity() != null
                && best.source().getEntity() == null) {
                best = entry;
            }
        }
        return best.source();
    }
}
