package net.iakee.hivemind.core.service;

import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveMindConfigStore;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Domain-segregated (ISP) context contracts and shared runtime value types
 * used by Hive Mind services.
 */
public final class HiveMindContexts {
    private HiveMindContexts() {
    }

    public static final double FRACTIONAL_EPSILON = 1.0E-6D;

    /**
     * Common read-only hive membership queries shared across domain contexts.
     */
    public interface HiveLookup {
        boolean isAttached(ServerPlayer player);

        @Nullable String getAttachedHiveId(UUID playerId);

        List<ServerPlayer> getOnlineMembers(String hiveId);

        List<ServerPlayer> getAliveMembers(String hiveId);
    }

    /**
     * Contract for {@link InventoryAndAmmoService}: shared inventory/equipment broadcasts, per-player
     * last-sent slot cache, held-item deferrals and authoritative ammo reservations while an item is in use.
     * Invariant: reservations and last-sent stacks are keyed by player UUID and cleared on detach.
     */
    public interface InventoryAmmo extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        Set<UUID> deferredHeldItemSyncs();

        Map<UUID, Map<Integer, ItemStack>> lastSentInventoryStacks();

        Map<UUID, AmmoReservation> activeAmmoReservations();

        Set<UUID> pendingStopUseSyncs();

        boolean isSyncingSelectedSlot();

        void setSyncingSelectedSlot(boolean syncing);

        void setLastAppliedSlotSync(HiveMindConfig.SlotSyncState state);
    }

    /**
     * Contract for {@link SharedStorageService}: opt-in remote storage UI broadcasting across Hive members
     * and deterministic stale-click rejection.
     */
    public interface SharedStorage extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        InventoryAndAmmoService inventoryAndAmmo();
    }

    /**
     * Contract for {@link EffectSyncService}: canonical hive effect state, affinity-replicated coarse effects,
     * translucency sync and splash-potion impact tracking. Guards {@code syncingEffects} and the vitals-cascade
     * suppression flags so effect propagation never re-enters itself.
     */
    public interface EffectSync extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        boolean isVitalHazardTarget(ServerPlayer player);

        Map<UUID, Set<Holder<MobEffect>>> replicatedCoarseEffects();

        Set<UUID> lastSyncedTranslucentIds();

        void setLastSyncedTranslucentIds(Set<UUID> ids);

        @Nullable SplashImpactState getSplashImpact();

        void setSplashImpact(@Nullable SplashImpactState state);

        boolean isSyncingEffects();

        void setSyncingEffects(boolean syncing);

        boolean isSuppressAffinityVitalsCascade();

        void setSuppressAffinityVitalsCascade(boolean suppress);

        boolean isApplyingUnscaledHungerEffect();

        void setApplyingUnscaledHungerEffect(boolean applying);

        @Nullable Holder<MobEffect> getActivePeriodicDotEffect();

        void setActivePeriodicDotEffect(@Nullable Holder<MobEffect> effect);

        SocialEntityService socialEntity();
    }

    /**
     * Contract for {@link SharedVitalsService}: health, absorption, healing remainders, weighted hunger and
     * peaceful-regeneration election. Reads (but never owns) the damage/death guards so vitals sync stays
     * silent while damage propagation or a death cascade is in progress.
     */
    public interface SharedVitals extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        boolean isVitalHazardTarget(ServerPlayer player);

        int getHungerScaleDenominator(String hiveId);

        boolean isSyncingHealth();

        void setSyncingHealth(boolean syncing);

        boolean isSyncingAffinityDamage();

        boolean isSuppressAffinityVitalsCascade();

        void setSuppressAffinityVitalsCascade(boolean suppress);

        boolean isApplyingUnscaledHungerEffect();

        boolean isCascadingDeath();
    }

    /**
     * Contract for {@link DamageAndKnockbackService}: hazard cap windows, affinity-scaled damage propagation,
     * death-message attribution and shared knockback. Owns the {@code syncingAffinityDamage} and
     * {@code syncingKnockback} re-entrancy guards; delegates lethal outcomes to {@link DeathCascadeService}.
     */
    public interface DamageAndKnockback extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        Map<UUID, List<PendingDamageContribution>> pendingDamageSources();

        Map<UUID, Component> pendingDeathMessages();

        @Nullable Holder<MobEffect> getActivePeriodicDotEffect();

        boolean isSyncingHealth();

        boolean isSyncingAffinityDamage();

        void setSyncingAffinityDamage(boolean syncing);

        boolean isSuppressAffinityVitalsCascade();

        boolean isSyncingKnockback();

        void setSyncingKnockback(boolean syncing);

        boolean isCascadingDeath();

        DeathCascadeService deathCascade();
    }

    /**
     * Contract for {@link EnvironmentSyncService}: once-per-tick shared air, fire and freeze state.
     * Owns the {@code syncingEnvironment} guard and hands environment-driven effects to {@link EffectSyncService}.
     */
    public interface EnvironmentSync extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        HiveMindConfigStore configStore();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        boolean isVitalHazardTarget(ServerPlayer player);

        boolean isSyncingEnvironment();

        void setSyncingEnvironment(boolean syncing);

        EffectSyncService effectSync();
    }

    /**
     * Contract for {@link ProgressionService}: weighted XP, enchantment seed, respawn point, advancements and
     * recipes. Each domain owns its own {@code syncing*} guard so a broadcast never echoes back to its source.
     */
    public interface Progression extends HiveLookup {
        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        int getHungerScaleDenominator(String hiveId);

        boolean isCascadingDeath();

        boolean isSyncingExperience();

        void setSyncingExperience(boolean syncing);

        boolean isSyncingAdvancements();

        void setSyncingAdvancements(boolean syncing);

        boolean isSyncingRecipes();

        void setSyncingRecipes(boolean syncing);

        boolean isSyncingRespawn();

        void setSyncingRespawn(boolean syncing);
    }

    /**
     * Contract for {@link GroundSleepService}: collective sleep/wake of online members, guarded by
     * {@code syncingGroupSleep} so waking one member does not recursively wake the group again.
     */
    public interface GroundSleep extends HiveLookup {
        boolean isSyncingGroupSleep();

        void setSyncingGroupSleep(boolean syncing);
    }

    /**
     * Contract for {@link SocialEntityService}: hive-scoped villager reputation, offline zombie-villager cure credit
     * and friendly-pet targeting. Uses the last known hive of offline players, so it never requires them online.
     */
    public interface SocialEntity extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        @Nullable String getKnownHiveId(UUID playerId);
    }

    /**
     * Contract for {@link DeathCascadeService}: linked deaths, group totems, canonical death loot and death chat.
     * Owns {@code cascadingDeath}, {@code closingDeathContainer} and {@code handlingGroupTotem}; other services
     * read {@code isCascadingDeath()} to stay inert while a cascade runs.
     */
    public interface DeathCascade extends HiveLookup {
        HiveMindData data();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        Map<UUID, DamageSource> dyingDamageSources();

        Map<UUID, ServerPlayer> activeDeathLootTargets();

        Set<UUID> deadScreenPlayers();

        Map<UUID, CapturedDeathContext> capturedDeathContexts();

        Map<UUID, Component> pendingDeathMessages();

        Map<UUID, Component> lastHiveDeathMessages();

        Set<UUID> suppressDeathChat();

        Map<UUID, List<PendingDamageContribution>> pendingDamageSources();

        boolean isCascadingDeath();

        void setCascadingDeath(boolean cascading);

        boolean isClosingDeathContainer();

        void setClosingDeathContainer(boolean closing);

        boolean isHandlingGroupTotem();

        void setHandlingGroupTotem(boolean handling);

        void setSyncingExperience(boolean syncing);

        InventoryAndAmmoService inventoryAndAmmo();
    }

    /**
     * Contract for {@link TeleportService}: group ender-pearl, portal and End-credits teleports, guarded by
     * {@code syncingGroupTeleport} and skipped entirely during a death cascade.
     */
    public interface Teleport extends HiveLookup {
        HiveMindData data();

        boolean isCascadingDeath();

        boolean isSyncingGroupTeleport();

        void setSyncingGroupTeleport(boolean syncing);
    }

    /**
     * Contract for {@link AudioSyncService}: per-tick mob-sound deduplication, thread-local mob-sound/item-break
     * hook stacks and per-emitter cave-sound rate limiting. Holds no hive state of its own.
     */
    public interface AudioSync extends HiveLookup {
        HiveMindData data();

        Collection<String> getActiveHiveIds();

        Set<MobSoundDedupKey> recentMobSounds();

        long getRecentMobSoundGameTime();

        void setRecentMobSoundGameTime(long gameTime);

        List<Mob> activeMobSoundSources();

        List<Boolean> itemBreakHandledStack();

        Map<UUID, Long> lastCaveSoundGameTimes();
    }

    /**
     * Contract for {@link HiveCleanupService}: read access needed to evaluate and remove orphaned/inactive team
     * hives and stale personal states. Deliberately excludes attachment indexes so cleanup cannot mutate live sessions.
     */
    public interface HiveCleanup {
        MinecraftServer server();

        HiveMindData data();

        List<ServerPlayer> getOnlineMembers(String hiveId);
    }

    /**
     * Contract for {@link TeamLifecycleService}: player attach/detach, team-to-hive reconciliation, config
     * (re)load transitions and per-player transient cleanup. Widest context by design, because joining, leaving
     * or reloading must reset state owned by several other domains.
     */
    public interface TeamLifecycle extends HiveLookup {
        MinecraftServer server();

        HiveMindData data();

        HiveMindConfigStore configStore();

        @Nullable HiveMind getHiveForPlayer(ServerPlayer player);

        Collection<String> getActiveHiveIds();

        String resolvePlayerHiveId(ServerPlayer player);

        @Nullable String resolvePlayerHiveIdOrNull(ServerPlayer player);

        void indexAttachedPlayer(ServerPlayer player, String hiveId);

        void unindexAttachedPlayer(ServerPlayer player);

        Map<UUID, Long> pendingPostLoadChecks();

        Map<UUID, DamageSource> dyingDamageSources();

        Set<UUID> deadScreenPlayers();

        Map<UUID, ServerPlayer> activeDeathLootTargets();

        Map<UUID, Set<Holder<MobEffect>>> replicatedCoarseEffects();

        Map<UUID, List<PendingDamageContribution>> pendingDamageSources();

        Set<UUID> deferredHeldItemSyncs();

        Map<UUID, Map<Integer, ItemStack>> lastSentInventoryStacks();

        Map<UUID, AmmoReservation> activeAmmoReservations();

        Set<UUID> pendingStopUseSyncs();

        boolean isPendingInvalidAffinityChatWarning();

        void setPendingInvalidAffinityChatWarning(boolean pending);

        HiveMindConfig.SlotSyncState getLastAppliedSlotSync();

        void setSyncingHealth(boolean syncing);

        void setSyncingExperience(boolean syncing);

        void setSyncingAdvancements(boolean syncing);

        void setSyncingRecipes(boolean syncing);

        void setSyncingEnvironment(boolean syncing);

        void setSyncingRespawn(boolean syncing);

        int getTeamMutationDepth();

        void setTeamMutationDepth(int depth);

        Map<UUID, Map<String, PendingInvite>> pendingInvites();

        Map<String, Map<UUID, JoinRequest>> pendingJoinRequests();

        TeamLifecycleService teamLifecycle();

        InventoryAndAmmoService inventoryAndAmmo();

        EffectSyncService effectSync();

        EnvironmentSyncService environmentSync();

        HiveManagementService hiveManagement();

        SharedStorageService sharedStorage();
    }

    public record PendingInvite(
        String hiveId,
        UUID issuerUuid,
        boolean issuedByAdmin,
        long createdTick,
        long expiresAtTick
    ) {
        public boolean isExpired(long currentTick) {
            return currentTick >= this.expiresAtTick;
        }
    }

    /**
     * A pending request to join {@code hiveId}. {@code originHiveId} is where the requester stood when asking
     * ({@code null} = solo) and {@code originDeletionAcknowledged} records whether leaving it would already
     * delete it then (the client confirmed that via {@code runDeparture}); approval re-checks both (BL-022.02).
     */
    public record JoinRequest(
        String hiveId,
        UUID requesterUuid,
        String requesterName,
        long createdTick,
        long expiresAtTick,
        @Nullable String originHiveId,
        boolean originDeletionAcknowledged
    ) {
        public boolean isExpired(long currentTick) {
            return currentTick >= this.expiresAtTick;
        }
    }

    public record AmmoReservation(
        UUID playerUuid,
        @Nullable String hiveId,
        InteractionHand hand,
        ItemStack weaponSnapshot,
        ItemStack reservedStack,
        int sourceSlot
    ) {
    }

    public record MobSoundDedupKey(String hiveId, SoundEvent sound, SoundSource source, long seed) {
    }

    public record PendingDamageContribution(DamageSource source, double amount) {
    }

    public record CapturedDeathContext(Component deathMessage, @Nullable Entity secondaryEntity, boolean collectiveStarve) {
    }

    public record SplashEffectKey(String hiveId, Holder<MobEffect> effect) {
    }

    public record InstantaneousEffectKey(String hiveId, MobEffect effect) {
    }

    public static final class InstantaneousImpactEntry {
        public final MobEffect effect;
        public ServerPlayer target;
        public int amplifier;
        public double healthFactor;

        public InstantaneousImpactEntry(MobEffect effect, ServerPlayer target, int amplifier, double healthFactor) {
            this.effect = effect;
            this.target = target;
            this.amplifier = amplifier;
            this.healthFactor = healthFactor;
        }

        public void update(ServerPlayer candidateTarget, int candidateAmplifier, double candidateHealthFactor) {
            if (candidateAmplifier > this.amplifier
                || (candidateAmplifier == this.amplifier && candidateHealthFactor > this.healthFactor)) {
                this.target = candidateTarget;
                this.amplifier = candidateAmplifier;
                this.healthFactor = candidateHealthFactor;
            }
        }
    }

    public static final class SplashImpactAccumulator {
        public final String hiveId;
        public final Holder<MobEffect> effect;
        private final boolean stackDurations;
        public int totalDuration;
        public int amplifier;
        public boolean ambient;
        public boolean visible;

        public SplashImpactAccumulator(String hiveId, MobEffectInstance first, boolean stackDurations) {
            this.hiveId = hiveId;
            this.effect = first.getEffect();
            this.stackDurations = stackDurations;
            this.totalDuration = first.getDuration();
            this.amplifier = first.getAmplifier();
            this.ambient = first.isAmbient();
            this.visible = first.isVisible();
        }

        public void add(MobEffectInstance hitEffect) {
            if (this.stackDurations) {
                this.totalDuration += hitEffect.getDuration();
            } else if (hitEffect.getDuration() > this.totalDuration) {
                this.totalDuration = hitEffect.getDuration();
            }
            if (hitEffect.getAmplifier() > this.amplifier) {
                this.amplifier = hitEffect.getAmplifier();
            }
            this.ambient = this.ambient && hitEffect.isAmbient();
            this.visible = this.visible || hitEffect.isVisible();
        }
    }

    public static final class SplashImpactState {
        private final boolean stackDurations;
        public final Map<SplashEffectKey, SplashImpactAccumulator> entries = new LinkedHashMap<>();
        public final Map<InstantaneousEffectKey, InstantaneousImpactEntry> instantEntries = new LinkedHashMap<>();

        public SplashImpactState(boolean stackDurations) {
            this.stackDurations = stackDurations;
        }

        public void record(String hiveId, MobEffectInstance hitEffect) {
            SplashEffectKey key = new SplashEffectKey(hiveId, hitEffect.getEffect());
            SplashImpactAccumulator existing = this.entries.get(key);
            if (existing == null) {
                this.entries.put(key, new SplashImpactAccumulator(hiveId, hitEffect, this.stackDurations));
            } else {
                existing.add(hitEffect);
            }
        }

        public void recordInstantaneous(
            String hiveId,
            MobEffect effect,
            ServerPlayer target,
            int amplifier,
            double healthFactor
        ) {
            InstantaneousEffectKey key = new InstantaneousEffectKey(hiveId, effect);
            InstantaneousImpactEntry existing = this.instantEntries.get(key);
            if (existing == null) {
                this.instantEntries.put(key, new InstantaneousImpactEntry(effect, target, amplifier, healthFactor));
            } else {
                existing.update(target, amplifier, healthFactor);
            }
        }

        public boolean isEmpty() {
            return this.entries.isEmpty() && this.instantEntries.isEmpty();
        }
    }
}
