package net.iakee.hivemind.core.service;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.command.HiveMindCommand;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveEnchantmentMenuAccess;
import net.iakee.hivemind.core.HiveEquipmentAccess;
import net.iakee.hivemind.core.HiveFoodDataAccess;
import net.iakee.hivemind.core.HiveFoodDataFieldsAccess;
import net.iakee.hivemind.core.HiveInventoryAccess;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveJoinMessageFormatter;
import net.iakee.hivemind.core.HivePlayerAdvancementsAccess;
import net.iakee.hivemind.core.HivePlayerProgressAccess;
import net.iakee.hivemind.core.HiveRoutedNonNullList;
import net.iakee.hivemind.core.HiveServerRecipeBookAccess;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.core.PersonalInventoryState;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages player attachment, active-hive indexing, scoreboard team synchronization,
 * runtime settings transitions, activity metadata, and end-of-tick sync dispatch.
 *
 * <p><strong>Scope &amp; invariants:</strong> Retention policy and destructive cleanup live in
 * {@link HiveCleanupService}; this class keeps online-member indexes synchronized with
 * scoreboard teams and re-applies hive state on join/respawn/config updates.
 */
public final class TeamLifecycleService {
    private static final long POST_LOAD_SAFETY_DELAY_TICKS = 5L;
    private static final long ACTIVITY_TOUCH_INTERVAL_TICKS = 200L;

    private final HiveMindContexts.TeamLifecycle ctx;
    private final Set<UUID> joinAnnouncedPlayers = new HashSet<>();

    public TeamLifecycleService(HiveMindContexts.TeamLifecycle ctx) {
        this.ctx = ctx;
    }

    public void onServerStarted() {
        this.ctx.configStore().load();
        boolean invalidPending = this.ctx.configStore().consumeInvalidAffinityResetPending();
        this.ctx.setPendingInvalidAffinityChatWarning(invalidPending);
        if (invalidPending) {
            HiveMindMod.LOGGER.warn("Invalid Hive Mind affinity setting detected in config; affinity was reset to 100%.");
        }
        HiveMindData data = this.ctx.data();
        long nowEpoch = Instant.now().getEpochSecond();
        ServerScoreboard scoreboard = this.ctx.server().getScoreboard();
        boolean migrated = false;

        for (HiveMind hive : data.getAll()) {
            if (hive.getLastActiveEpoch() <= 0L) {
                hive.setLastActiveEpoch(nowEpoch);
                migrated = true;
            }
            if (hive.getId().startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
                String teamName = hive.getId().substring(HiveMindData.TEAM_HIVE_PREFIX.length());
                if (scoreboard.getPlayerTeam(teamName) == null && !hive.isOrphaned()) {
                    hive.markOrphaned(nowEpoch);
                    migrated = true;
                }
            }
        }
        for (PersonalInventoryState personal : data.getPersonalInventoriesView().values()) {
            if (personal.getLastActiveEpoch() <= 0L) {
                personal.setLastActiveEpoch(nowEpoch);
                migrated = true;
            }
        }
        if (migrated) {
            data.setDirty();
        }
    }

    public void onServerStopped() {
        this.ctx.data().setDirty();
    }

    public void onBeforeSave() {
        HiveMindData data = this.ctx.data();
        if (!data.getAll().isEmpty()) {
            data.setDirty();
        }
    }

    public void onPlayerJoin(ServerPlayer player) {
        HiveMindData data = this.ctx.data();
        if (data.consumePendingSoloWipe(player.getUUID()) && player.getTeam() == null) {
            wipeAndRespawnPlayerSolo(player);
            return;
        }
        boolean wasSolo = data.isSoloPlayer(player.getUUID());
        if (player.getTeam() == null) {
            DefaultHiveJoinMode joinMode = HiveMindConfig.getDefaultHiveJoinMode();
            if (!HiveMindConfig.isAllowNoHiveEnabled() && joinMode == DefaultHiveJoinMode.EVERYONE) {
                data.removeSoloPlayer(player.getUUID());
            } else if (!data.isSoloPlayer(player.getUUID())) {
                if (joinMode == DefaultHiveJoinMode.NOBODY) {
                    data.addSoloPlayer(player.getUUID());
                } else if (joinMode == DefaultHiveJoinMode.SELECTED
                    && !HiveMindConfig.isPlayerInDefaultHiveRoster(player.getUUID(), player.getGameProfile().name())) {
                    data.addSoloPlayer(player.getUUID());
                }
            }
        } else {
            data.removeSoloPlayer(player.getUUID());
        }
        if (wasSolo && this.ctx.resolvePlayerHiveIdOrNull(player) != null) {
            // Saved player data holds what they gathered while solo; keep it instead of overwriting it.
            releaseSoloBelongings(player);
        }
        attachPlayer(player, true, true);
        if (this.ctx.isAttached(player)) {
            dropHiddenPersonalItemsOnHiveEntry(player);
            this.ctx.pendingPostLoadChecks().put(player.getUUID(), this.ctx.server().overworld().getGameTime() + 20L);
        }
    }

    public void onPlayerLoaded(ServerPlayer player) {
        if (!this.ctx.isAttached(player)) {
            syncGroundSleepStateToViewer(player);
            HiveMindNetworking.syncUnderwaterToPlayer(player, false, false);
            this.ctx.hiveManagement().syncStateToAll();
            broadcastInvalidAffinityWarningIfPending();
            return;
        }
        resyncPlayerFromHive(player);
        syncGroundSleepStateToViewer(player);
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        HiveSettings settings = hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
        HiveMindNetworking.syncToPlayer(player, settings);
        this.ctx.hiveManagement().syncStateToAll();
        this.ctx.pendingPostLoadChecks().put(
            player.getUUID(),
            this.ctx.server().overworld().getGameTime() + POST_LOAD_SAFETY_DELAY_TICKS
        );
        broadcastInvalidAffinityWarningIfPending();
        announceJoinIfPending(player);
    }

    public void onPlayerChangedWorld(ServerPlayer player) {
        syncGroundSleepStateToViewer(player);
        if (!this.ctx.isAttached(player)) {
            HiveMindNetworking.syncUnderwaterToPlayer(player, false, false);
            this.ctx.hiveManagement().syncStateToPlayer(player);
            return;
        }
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        HiveSettings settings = hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
        HiveMindNetworking.syncToPlayer(player, settings);
        this.ctx.environmentSync().syncUnderwaterOnJoin(player);
        this.ctx.hiveManagement().syncStateToPlayer(player);
    }

    public void syncGroundSleepStateToViewer(ServerPlayer viewer) {
        for (ServerPlayer other : viewer.level().players()) {
            HiveLivingEntityAccess access = (HiveLivingEntityAccess) other;
            boolean groundSleeping = access.hivemind$isGroundSleeping();
            Direction orientation = access.hivemind$getGroundSleepOrientation();
            HiveMindNetworking.sendGroundSleepUpdateToViewer(
                viewer,
                other,
                groundSleeping,
                orientation != null ? orientation : Direction.NORTH
            );
        }
    }

    private void announceJoinIfPending(ServerPlayer player) {
        if (!this.joinAnnouncedPlayers.add(player.getUUID())) {
            return;
        }
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        if (hive == null) {
            return;
        }
        String hiveId = hive.getId();
        HiveSettings settings = hive.effectiveSettings();
        List<String> otherNames = new ArrayList<>();
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            if (!member.getUUID().equals(player.getUUID())) {
                otherNames.add(member.getGameProfile().name());
            }
        }
        int affinityPercent = settings.affinity();
        String displayName = HiveManagementService.displayName(hiveId, this.ctx.data(), this.ctx.server());
        Component summary = HiveJoinMessageFormatter.buildJoinSummaryMessageWithName(displayName, otherNames, affinityPercent);
        player.sendSystemMessage(HiveMindLang.localizeForPlayer(summary, player));
        if (HiveMindConfig.isVisitorTutorialToastsEnabled()) {
            boolean showCommandsGuide = HiveMindCommand.canUseCommands(player);
            HiveMindNetworking.sendOnboardingToasts(
                player,
                HiveMindOnboardingPayload.fromSettings(
                    displayName,
                    otherNames.size(),
                    showCommandsGuide,
                    settings
                )
            );
        }
    }

    public void notifyIfInvalidAffinityReset() {
        if (HiveMindConfig.consumeInvalidAffinityResetPending()) {
            HiveMindMod.LOGGER.warn("Invalid Hive Mind affinity setting detected in config; affinity was reset to 100%.");
            this.ctx.setPendingInvalidAffinityChatWarning(true);
        }
        broadcastInvalidAffinityWarningIfPending();
    }

    private void broadcastInvalidAffinityWarningIfPending() {
        if (!this.ctx.isPendingInvalidAffinityChatWarning() || this.ctx.server().getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        this.ctx.setPendingInvalidAffinityChatWarning(false);
        Component warning = HiveMindLang.translatable("hivemind.warning.affinity_reset");
        this.ctx.server().getPlayerList().broadcastSystemMessage(
            warning,
            recipient -> HiveMindLang.localizeForPlayer(warning, recipient),
            false
        );
    }

    public void onPlayerLeave(ServerPlayer player) {
        this.joinAnnouncedPlayers.remove(player.getUUID());
        this.ctx.inventoryAndAmmo().releaseAmmoReservation(player, null);
        this.ctx.pendingPostLoadChecks().remove(player.getUUID());
        this.ctx.dyingDamageSources().remove(player.getUUID());
        this.ctx.deadScreenPlayers().remove(player.getUUID());

        long nowEpoch = Instant.now().getEpochSecond();
        long gameTime = this.ctx.server().overworld().getGameTime();
        HiveMindData data = this.ctx.data();
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        if (hive != null) {
            HiveSettings settings = hive.effectiveSettings();
            if (settings.isFullAffinity() && !player.isDeadOrDying()) {
                if (settings.syncEffects()) {
                    hive.snapshotEffectsFrom(player.getActiveEffects());
                }
                hive.setHealth(player.getHealth());
                hive.setAbsorption(player.getAbsorptionAmount());
            }
            hive.touchActivity(nowEpoch, gameTime);
            data.setDirty();
        }

        PersonalInventoryState personal = data.getPersonalStateIfPresent(player.getUUID());
        if (personal != null) {
            if (personal.isEmpty()) {
                data.removePersonalState(player.getUUID());
            } else {
                personal.touchActivity(nowEpoch, gameTime);
                data.setDirty();
            }
        }
        detachPlayer(player);
        this.ctx.hiveManagement().onPlayerDisconnected(player.getUUID());
        this.ctx.hiveManagement().syncStateToAll();
    }

    public void onPlayerAfterRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer, boolean alive) {
        detachPlayer(oldPlayer);
        this.ctx.deadScreenPlayers().remove(newPlayer.getUUID());

        String hiveId = this.ctx.resolvePlayerHiveIdOrNull(newPlayer);
        if (hiveId == null) {
            newPlayer.level().getChunkSource().chunkMap.move(newPlayer);
            syncGroundSleepStateToViewer(newPlayer);
            HiveMindNetworking.syncUnderwaterToPlayer(newPlayer, false, false);
            this.ctx.hiveManagement().syncStateToPlayer(newPlayer);
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = getOrCreateActiveHive(data, hiveId);
        if (!hive.isInitialized()) {
            hive.markInitializedEmpty();
        }

        if (!alive && hive.effectiveSettings().isFullAffinity()) {
            boolean anyAliveMember = !this.ctx.getAliveMembers(hiveId).isEmpty();
            if (!anyAliveMember) {
                hive.resetVitalsForRespawn(newPlayer.getMaxHealth());
            }
        }

        hive.touchActivity(Instant.now().getEpochSecond(), this.ctx.server().overworld().getGameTime());
        data.setDirty();
        attachPlayer(newPlayer, false, true);
        dropHiddenPersonalItemsOnHiveEntry(newPlayer);
        newPlayer.level().getChunkSource().chunkMap.move(newPlayer);
        syncGroundSleepStateToViewer(newPlayer);
        this.ctx.hiveManagement().syncStateToPlayer(newPlayer);
    }

    private HiveMind getOrCreateActiveHive(HiveMindData data, String hiveId) {
        HiveMind existing = data.getIfPresent(hiveId);
        if (existing != null && existing.isOrphaned()) {
            // A previous team with this name was removed; recreate cleanly instead of inheriting stale state.
            data.removeHive(hiveId);
        }
        return data.getOrCreate(hiveId);
    }

    public void attachPlayer(ServerPlayer player, boolean allowInitialCapture, boolean syncVitals) {
        String hiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
        if (hiveId == null) {
            return;
        }
        HiveMindData data = this.ctx.data();
        data.removeSoloPlayer(player.getUUID());
        HiveMind hive = getOrCreateActiveHive(data, hiveId);
        PersonalInventoryState personal = data.getOrCreatePersonalState(player.getUUID());

        long nowEpoch = Instant.now().getEpochSecond();
        long gameTime = this.ctx.server().overworld().getGameTime();
        if (!hive.isInitialized()) {
            if (allowInitialCapture && HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
                hive.initializeFrom(player, personal);
            } else {
                hive.markInitializedEmpty();
            }
            data.setDirty();
        }
        if (!hive.isWorldDefaultHive()) {
            hive.recordKnownMember(player.getUUID(), player.getGameProfile().name());
        }
        hive.touchActivity(nowEpoch, gameTime);
        personal.touchActivity(nowEpoch, gameTime);

        this.ctx.indexAttachedPlayer(player, hiveId);
        HiveSettings settings = hive.effectiveSettings();

        ((HiveInventoryAccess) player.getInventory())
            .hivemind$setItems(HiveRoutedNonNullList.create(hive.getItems(), personal.getHotbarItems(), hive::effectiveSettings));
        ((HiveInventoryAccess) player.getEnderChestInventory()).hivemind$setItems(hive.getEnderChestItems());
        HiveEquipmentAccess equipAccess = (HiveEquipmentAccess) ((HiveLivingEntityAccess) player).hivemind$getEquipment();
        equipAccess.hivemind$setEquipmentItems(hive.getEquipmentMap());
        equipAccess.hivemind$setRoutedMaps(hive.getEquipmentMap(), personal.getEquipmentMap(), hive::effectiveSettings);
        ((HiveFoodDataAccess) player).hivemind$setFoodData(hive.getFoodData());

        this.ctx.setSyncingRespawn(true);
        try {
            player.setRespawnPosition(hive.getRespawnConfig(), false);
        } finally {
            this.ctx.setSyncingRespawn(false);
        }

        ((HivePlayerProgressAccess) player).hivemind$setEnchantmentSeed(hive.getEnchantmentSeed());

        if (settings.syncAdvancements()) {
            this.ctx.setSyncingAdvancements(true);
            try {
                ((HivePlayerAdvancementsAccess) player.getAdvancements())
                    .hivemind$syncFromHive(this.ctx.server().getAdvancements(), hive.getAdvancements());
            } finally {
                this.ctx.setSyncingAdvancements(false);
            }
        }

        this.ctx.setSyncingRecipes(true);
        try {
            ((HiveServerRecipeBookAccess) player.getRecipeBook())
                .hivemind$syncFromHive(hive.getKnownRecipes(), hive.getHighlightRecipes(), player);
        } finally {
            this.ctx.setSyncingRecipes(false);
        }

        if (settings.isMainHandSynced()) {
            this.ctx.inventoryAndAmmo().applySelectedSlotToMember(player, hive.getSelectedHotbarSlot(), false);
        }
        ((HiveLivingEntityAccess) player).hivemind$detectEquipmentUpdates();
        this.ctx.inventoryAndAmmo().flushPendingSyncDrops(hive, data, player);

        if (syncVitals && !player.isDeadOrDying()) {
            syncVitalsToPlayer(player, hiveId, hive, true, true);
        } else {
            this.ctx.environmentSync().syncUnderwaterOnJoin(player);
        }
        HiveMindNetworking.syncToPlayer(player, settings);

        player.inventoryMenu.sendAllDataToRemote();
    }

    public void detachPlayer(ServerPlayer player) {
        this.ctx.sharedStorage().onPlayerDetached(player);
        this.ctx.unindexAttachedPlayer(player);
        this.ctx.replicatedCoarseEffects().remove(player.getUUID());
        this.ctx.effectSync().clearReplicatedEffectsFromPlayer(player);
        HiveMindNetworking.syncUnderwaterToPlayer(player, false, false);
        this.ctx.activeDeathLootTargets().remove(player.getUUID());
        this.ctx.deadScreenPlayers().remove(player.getUUID());
        this.ctx.deferredHeldItemSyncs().remove(player.getUUID());
        this.ctx.lastSentInventoryStacks().remove(player.getUUID());
        this.ctx.activeAmmoReservations().remove(player.getUUID());
        this.ctx.pendingStopUseSyncs().remove(player.getUUID());
        ((HiveInventoryAccess) player.getInventory())
            .hivemind$setItems(NonNullList.withSize(HiveMind.MAIN_INVENTORY_SIZE, ItemStack.EMPTY));
        ((HiveInventoryAccess) player.getEnderChestInventory())
            .hivemind$setItems(NonNullList.withSize(HiveMind.ENDER_CHEST_SIZE, ItemStack.EMPTY));
        HiveEquipmentAccess equipAccess = (HiveEquipmentAccess) ((HiveLivingEntityAccess) player).hivemind$getEquipment();
        equipAccess.hivemind$setRoutedMaps(null, null, null);
        equipAccess.hivemind$setEquipmentItems(new EnumMap<>(EquipmentSlot.class));
        ((HiveFoodDataAccess) player).hivemind$setFoodData(new FoodData());
    }

    /**
     * Detaches the player into the solo (no-hive) state, wipes all items, Ender Chest,
     * equipment, XP, active effects, vitals, and personal overrides, and respawns them
     * cleanly at the world spawn so nothing carried inside a Hive can leak out.
     */
    public void wipeAndRespawnPlayerSolo(ServerPlayer player) {
        if (player == null) {
            return;
        }
        HiveMindData data = this.ctx.data();
        data.addSoloPlayer(player.getUUID());
        data.removePersonalState(player.getUUID());
        data.setDirty();
        this.ctx.hiveManagement().onPlayerHiveChanged(player.getUUID());

        if (player.isUsingItem()) {
            player.stopUsingItem();
        }
        if (player.isSleeping()) {
            player.stopSleeping();
        }
        if (!player.isDeadOrDying()) {
            player.closeContainer();
        }
        this.ctx.pendingDamageSources().remove(player.getUUID());

        detachPlayer(player);

        player.getInventory().clearContent();
        player.inventoryMenu.getCraftSlots().clearContent();
        player.containerMenu.setCarried(ItemStack.EMPTY);
        player.getEnderChestInventory().clearContent();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            player.setItemSlot(slot, ItemStack.EMPTY);
        }
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.experienceProgress = 0.0F;
        player.removeAllEffects();
        player.setHealth(player.getMaxHealth());
        player.setAbsorptionAmount(0.0F);
        FoodData food = player.getFoodData();
        food.setFoodLevel(20);
        food.setSaturation(5.0F);
        ((HiveFoodDataFieldsAccess) food).hivemind$setExhaustionLevel(0.0F);
        ((HiveFoodDataFieldsAccess) food).hivemind$setTickTimer(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.clearFire();
        player.setTicksFrozen(0);
        player.setRespawnPosition(null, false);
        player.resetFallDistance();
        player.resetCurrentImpulseContext();

        TeleportTransition respawn = player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING);
        ServerPlayer target = player.teleport(respawn);
        if (target == null) {
            target = player;
        }
        target.resetFallDistance();
        target.resetCurrentImpulseContext();

        if (target.connection != null) {
            target.inventoryMenu.sendAllDataToRemote();
            target.connection.send(new ClientboundSetHealthPacket(
                target.getHealth(),
                target.getFoodData().getFoodLevel(),
                target.getFoodData().getSaturationLevel()
            ));
            target.connection.send(new ClientboundSetExperiencePacket(
                target.experienceProgress,
                target.totalExperience,
                target.experienceLevel
            ));
        }
        HiveMindNetworking.syncUnderwaterToPlayer(target, false, false);
    }

    /**
     * Drops everything a solo (unattached) player carries — inventory, armor/offhand, cursor stack,
     * 2x2 crafting grid, Ender Chest and XP — at their feet right before they are attached to a Hive
     * (BL-022.01). Attaching swaps the player's lists for the Hive's, so without this everything
     * gathered outside a Hive would be discarded silently. Dropped stacks are then picked up into the
     * Hive's shared/personal routing like any other loot. No-op for players already attached.
     */
    public void releaseSoloBelongings(ServerPlayer player) {
        if (player == null || this.ctx.isAttached(player)) {
            return;
        }
        List<ItemStack> drops = new ArrayList<>();
        ItemStack carried = player.containerMenu.getCarried();
        if (!carried.isEmpty()) {
            drops.add(carried);
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        collectAndClear(player.inventoryMenu.getCraftSlots(), drops);
        collectAndClear(player.getInventory(), drops);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack equipped = player.getItemBySlot(slot);
            if (!equipped.isEmpty()) {
                drops.add(equipped);
                player.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        collectAndClear(player.getEnderChestInventory(), drops);
        for (ItemStack stack : drops) {
            player.drop(stack, false, Prediction.SERVER_ONLY);
        }

        // totalExperience is not updated by level-only grants (e.g. /xp add levels), so derive points from the bar.
        int xp = Math.max(Math.max(0, player.totalExperience), experiencePointsFor(player.experienceLevel, player.experienceProgress));
        if (xp > 0 && player.level() instanceof ServerLevel serverLevel) {
            ExperienceOrb.award(serverLevel, player.position(), xp);
        }
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.experienceProgress = 0.0F;
        player.totalExperience = 0;
        if (!drops.isEmpty() || xp > 0) {
            player.sendSystemMessage(HiveMindLang.localizeForPlayer(
                HiveMindLang.translatable("hivemind.info.solo_belongings_dropped").withStyle(ChatFormatting.YELLOW),
                player
            ));
        }
    }

    /**
     * BL-022.03: on entering a Hive, personal stacks for slots this Hive shares would stay hidden, so drop them.
     */
    private void dropHiddenPersonalItemsOnHiveEntry(ServerPlayer player) {
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        if (hive == null) {
            return;
        }
        if (this.ctx.inventoryAndAmmo().dropHiddenPersonalItemsOnHiveEntry(hive, player) > 0) {
            player.sendSystemMessage(HiveMindLang.localizeForPlayer(
                HiveMindLang.translatable("hivemind.info.hidden_personal_items_dropped").withStyle(ChatFormatting.YELLOW),
                player
            ));
        }
    }

    /** Experience points represented by {@code level} full levels plus {@code progress} of the next (vanilla curve). */
    static int experiencePointsFor(int level, float progress) {
        long points = 0L;
        for (int l = 0; l < Math.max(0, level); l++) {
            points += xpNeededForNextLevel(l);
        }
        points += Math.round(Mth.clamp(progress, 0.0F, 1.0F) * xpNeededForNextLevel(Math.max(0, level)));
        return (int) Math.min(Integer.MAX_VALUE, points);
    }

    private static int xpNeededForNextLevel(int level) {
        if (level >= 30) {
            return 112 + (level - 30) * 9;
        }
        return level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
    }

    private static void collectAndClear(Container container, List<ItemStack> drops) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.removeItemNoUpdate(i);
            if (!stack.isEmpty()) {
                drops.add(stack);
            }
        }
    }

    public void resyncPlayerFromHive(ServerPlayer player) {
        resyncPlayerFromHive(player, true);
    }

    public void resyncPlayerFromHive(ServerPlayer player, boolean snapshotFromOtherMember) {
        if (!this.ctx.isAttached(player) || player.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return;
        }

        if (hive.effectiveSettings().isMainHandSynced()) {
            this.ctx.inventoryAndAmmo().applySelectedSlotToMember(player, hive.getSelectedHotbarSlot(), true);
        }
        ((HiveLivingEntityAccess) player).hivemind$detectEquipmentUpdates();
        player.containerMenu.broadcastChanges();
        syncVitalsToPlayer(player, hiveId, hive, false, snapshotFromOtherMember);
        ((HivePlayerProgressAccess) player).hivemind$setEnchantmentSeed(hive.getEnchantmentSeed());
        if (player.containerMenu instanceof HiveEnchantmentMenuAccess enchantMenu
            && enchantMenu.hivemind$getSeed() != hive.getEnchantmentSeed()) {
            enchantMenu.hivemind$refreshSeed(hive.getEnchantmentSeed());
        }
        player.inventoryMenu.sendAllDataToRemote();
        if (player.containerMenu != player.inventoryMenu) {
            player.containerMenu.sendAllDataToRemote();
        }
    }

    public void syncVitalsToPlayer(
        ServerPlayer player,
        String hiveId,
        HiveMind hive,
        boolean forceApplyEffects,
        boolean snapshotFromOtherMember
    ) {
        HiveSettings settings = hive.effectiveSettings();
        if (settings.isFullAffinity()) {
            ServerPlayer otherAliveRep = null;
            if (snapshotFromOtherMember) {
                for (ServerPlayer member : this.ctx.getAliveMembers(hiveId)) {
                    if (member != player) {
                        otherAliveRep = member;
                        break;
                    }
                }
            }

            if (otherAliveRep != null) {
                if (settings.syncEffects()) {
                    hive.snapshotEffectsFrom(otherAliveRep.getActiveEffects());
                }
                hive.setHealth(otherAliveRep.getHealth());
                hive.setAbsorption(otherAliveRep.getAbsorptionAmount());
            } else if (hive.getHealth() <= 0.0F) {
                hive.resetVitalsForRespawn(player.getMaxHealth());
                this.ctx.data().setDirty();
            }

            if (settings.syncEffects() && (forceApplyEffects || this.ctx.effectSync().effectsDiffer(player, hive))) {
                this.ctx.effectSync().applyHiveEffectsToPlayer(player, hive);
            }

            this.ctx.setSyncingHealth(true);
            try {
                float targetHealth = hive.getHealth() > 0.0F ? hive.getHealth() : player.getMaxHealth();
                player.setHealth(Mth.clamp(targetHealth, 0.01F, player.getMaxHealth()));
                player.setAbsorptionAmount(Mth.clamp(hive.getAbsorption(), 0.0F, player.getMaxAbsorption()));
            } finally {
                this.ctx.setSyncingHealth(false);
            }

            this.ctx.setSyncingEnvironment(true);
            try {
                player.setAirSupply(Mth.clamp(hive.getAirSupply(), -20, player.getMaxAirSupply()));
                player.setRemainingFireTicks(hive.getRemainingFireTicks());
                player.setSharedFlagOnFire(hive.getRemainingFireTicks() > 0);
                player.setTicksFrozen(hive.getTicksFrozen());
            } finally {
                this.ctx.setSyncingEnvironment(false);
            }
        }

        this.ctx.setSyncingExperience(true);
        try {
            player.experienceLevel = hive.getExperienceLevel();
            player.totalExperience = hive.getTotalExperience();
            player.experienceProgress = hive.getExperienceProgress();
        } finally {
            this.ctx.setSyncingExperience(false);
        }

        player.connection.send(new ClientboundSetHealthPacket(
            player.getHealth(),
            hive.getFoodData().getFoodLevel(),
            hive.getFoodData().getSaturationLevel()
        ));
        player.connection.send(new ClientboundSetExperiencePacket(
            player.experienceProgress,
            player.totalExperience,
            player.experienceLevel
        ));
        HiveMind currentHive = this.ctx.getHiveForPlayer(player);
        HiveMindNetworking.syncUnderwaterToPlayer(
            player,
            settings.underwaterMuffle(),
            currentHive != null && currentHive.isAnyMemberUnderwater()
        );
    }

    public void beginTeamMutation() {
        this.ctx.setTeamMutationDepth(this.ctx.getTeamMutationDepth() + 1);
    }

    public void endTeamMutation() {
        int depth = this.ctx.getTeamMutationDepth();
        if (depth > 0) {
            this.ctx.setTeamMutationDepth(depth - 1);
        }
        if (this.ctx.getTeamMutationDepth() == 0) {
            syncAllPlayerTeams();
        }
    }

    public void syncAllPlayerTeams() {
        if (this.ctx.getTeamMutationDepth() > 0) {
            return;
        }

        boolean anyChanged = false;
        for (ServerPlayer player : this.ctx.server().getPlayerList().getPlayers()) {
            String currentHiveId = this.ctx.getAttachedHiveId(player.getUUID());
            String expectedHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
            if (!java.util.Objects.equals(expectedHiveId, currentHiveId)) {
                anyChanged = true;
                this.ctx.inventoryAndAmmo().releaseAmmoReservation(player, null);
                if (player.isUsingItem()) {
                    player.stopUsingItem();
                }
                if (currentHiveId != null) {
                    HiveMind oldHive = this.ctx.data().getIfPresent(currentHiveId);
                    if (oldHive != null) {
                        oldHive.clearPlayerRemainders(player.getUUID());
                        oldHive.removeKnownMember(player.getUUID());
                        this.ctx.data().setDirty();
                    }
                }
                this.ctx.pendingDamageSources().remove(player.getUUID());
                if (!player.isDeadOrDying()) {
                    player.closeContainer();
                }
                if (currentHiveId == null && expectedHiveId != null) {
                    // Solo -> Hive (create/join/invite/request/default or admin /team): detach would discard these.
                    releaseSoloBelongings(player);
                }
                this.ctx.hiveManagement().onPlayerHiveChanged(player.getUUID());
                detachPlayer(player);
                if (expectedHiveId != null) {
                    attachPlayer(player, false, true);
                    dropHiddenPersonalItemsOnHiveEntry(player);
                } else {
                    HiveMindNetworking.syncUnderwaterToPlayer(player, false, false);
                }
            }
        }
        if (anyChanged) {
            this.ctx.hiveManagement().syncStateToAll();
        }
    }

    public void onTeamRemoved(PlayerTeam team) {
        syncAllPlayerTeams();
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + team.getName();
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive != null) {
            hive.markOrphaned(Instant.now().getEpochSecond());
            this.ctx.data().setDirty();
        }
        this.ctx.hiveManagement().onHiveRemoved(hiveId);
        this.ctx.hiveManagement().syncStateToAll();
    }

    public void onTeamAdded(PlayerTeam team) {
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + team.getName();
        HiveMind existing = this.ctx.data().getIfPresent(hiveId);
        if (existing != null && existing.isOrphaned()) {
            this.ctx.data().removeHive(hiveId);
        }
        this.ctx.hiveManagement().syncStateToAll();
    }

    public void onConfigChanged() {
        onConfigChanged(null);
    }

    public void onConfigChanged(@Nullable ServerPlayer initiator) {
        HiveSettings globalSettings = this.ctx.configStore().toHiveSettings();
        HiveMindConfig.SlotSyncState currentSlotSync = globalSettings.slotSyncState();
        if (!this.ctx.getLastAppliedSlotSync().equals(currentSlotSync)) {
            this.ctx.inventoryAndAmmo().prepareSlotSyncTransition(
                initiator,
                this.ctx.getLastAppliedSlotSync(),
                currentSlotSync
            );
        }
        HiveMindData data = this.ctx.data();
        for (HiveMind hive : data.getAll()) {
            if (!hive.isCustomSettings()) {
                applySettingsTransitionForHive(hive, initiator, globalSettings);
            }
        }
        for (ServerPlayer player : this.ctx.server().getPlayerList().getPlayers()) {
            if (!HiveMindConfig.isAllowNoHiveEnabled()
                && HiveMindConfig.getDefaultHiveJoinMode() == DefaultHiveJoinMode.EVERYONE
                && player.getTeam() == null
                && data.isSoloPlayer(player.getUUID())) {
                data.removeSoloPlayer(player.getUUID());
                if (!player.isDeadOrDying()) {
                    player.closeContainer();
                }
                releaseSoloBelongings(player);
                this.ctx.hiveManagement().onPlayerHiveChanged(player.getUUID());
                attachPlayer(player, false, true);
                dropHiddenPersonalItemsOnHiveEntry(player);
                continue;
            }
            HiveMind hive = this.ctx.getHiveForPlayer(player);
            if (hive != null && !hive.isCustomSettings()) {
                dropHiddenPersonalItemsOnHiveEntry(player);
                resyncPlayerFromHive(player, false);
                HiveMindNetworking.syncToPlayer(player, hive.effectiveSettings());
            }
        }
        data.setDirty();
        this.ctx.sharedStorage().onConfigChanged();
        this.ctx.effectSync().syncTranslucencyIfChanged();
        this.ctx.hiveManagement().syncStateToAll();
    }

    public void onHiveSettingsChanged(HiveMind hive, @Nullable ServerPlayer initiator) {
        if (hive == null) {
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveSettings nextSettings = hive.effectiveSettings();
        this.ctx.inventoryAndAmmo().prepareSlotSyncTransitionForHive(
            hive,
            initiator,
            hive.getLastAppliedSlotSync(),
            nextSettings.slotSyncState()
        );
        applySettingsTransitionForHive(hive, initiator, nextSettings);
        this.ctx.sharedStorage().onHiveSettingsChanged(hive);
        String hiveId = hive.getId();
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            dropHiddenPersonalItemsOnHiveEntry(member);
            resyncPlayerFromHive(member, false);
            HiveMindNetworking.syncToPlayer(member, nextSettings);
        }
        data.setDirty();
        this.ctx.effectSync().syncTranslucencyIfChanged();
    }

    private void applySettingsTransitionForHive(
        HiveMind hive,
        @Nullable ServerPlayer initiator,
        HiveSettings nextSettings
    ) {
        String hiveId = hive.getId();
        hive.clearHazardWindows();

        boolean prevEffects = hive.isLastAppliedSyncEffects();
        boolean nextEffects = nextSettings.syncEffects();
        boolean prevAdvancements = hive.isLastAppliedSyncAdvancements();
        boolean nextAdvancements = nextSettings.syncAdvancements();
        int prevAffinity = hive.getLastAppliedAffinityPercent();
        int nextAffinity = nextSettings.affinity();
        boolean affinityBecameFull = prevAffinity < HiveMindConfig.MAX_AFFINITY && nextSettings.isFullAffinity();

        if (prevEffects && !nextEffects) {
            hive.getEffects().clear();
            hive.clearAllEffectRemainders();
            hive.clearPrimaryEffectTickers();
        }
        if (nextSettings.isFullAffinity() || !nextEffects || nextAffinity <= 0) {
            for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
                this.ctx.replicatedCoarseEffects().remove(member.getUUID());
                this.ctx.effectSync().clearReplicatedEffectsFromPlayer(member);
            }
        }

        hive.setLastAppliedSlotSync(nextSettings.slotSyncState());
        hive.setLastAppliedSyncEffects(nextEffects);
        hive.setLastAppliedSyncAdvancements(nextAdvancements);
        hive.setLastAppliedAffinityPercent(nextAffinity);

        List<ServerPlayer> online = this.ctx.getOnlineMembers(hiveId);
        if (!prevAdvancements && nextAdvancements && !online.isEmpty()) {
            for (ServerPlayer member : online) {
                ((HivePlayerAdvancementsAccess) member.getAdvancements())
                    .hivemind$exportProgress()
                    .forEach((advId, memberProg) -> {
                        AdvancementHolder holder = this.ctx.server().getAdvancements().get(advId);
                        if (holder != null) {
                            for (String criterion : memberProg.getCompletedCriteria()) {
                                hive.grantAdvancementCriterion(holder, criterion);
                            }
                        }
                    });
            }
            this.ctx.setSyncingAdvancements(true);
            try {
                for (ServerPlayer member : online) {
                    ((HivePlayerAdvancementsAccess) member.getAdvancements())
                        .hivemind$syncFromHive(this.ctx.server().getAdvancements(), hive.getAdvancements());
                }
            } finally {
                this.ctx.setSyncingAdvancements(false);
            }
        }

        List<ServerPlayer> alive = this.ctx.getAliveMembers(hiveId);
        if (nextSettings.isFullAffinity()) {
            for (ServerPlayer member : online) {
                this.ctx.pendingDamageSources().remove(member.getUUID());
            }
            hive.clearAllPlayerRemainders();
            if (!alive.isEmpty()) {
                ServerPlayer rep = alive.getFirst();
                if (nextEffects) {
                    if (affinityBecameFull) {
                        this.ctx.effectSync().snapshotMergedNonReplicatedEffects(hive, alive);
                    } else {
                        hive.snapshotEffectsFrom(rep.getActiveEffects());
                    }
                }
                hive.setHealth(rep.getHealth());
                hive.setAbsorption(rep.getAbsorptionAmount());
            }
        }

        boolean underwater = this.ctx.environmentSync().computeHiveUnderwaterState(hive, alive);
        hive.setAnyMemberUnderwater(underwater);
        for (ServerPlayer member : online) {
            HiveMindNetworking.syncUnderwaterToPlayer(member, nextSettings.underwaterMuffle(), underwater);
        }
    }

    public void onEndServerTick() {
        syncAllPlayerTeams();

        MinecraftServer server = this.ctx.server();
        long gameTime = server.overworld().getGameTime();
        if (!this.ctx.pendingPostLoadChecks().isEmpty()) {
            List<UUID> duePlayers = null;
            Iterator<Map.Entry<UUID, Long>> it = this.ctx.pendingPostLoadChecks().entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Long> entry = it.next();
                if (gameTime >= entry.getValue()) {
                    if (duePlayers == null) {
                        duePlayers = new ArrayList<>();
                    }
                    duePlayers.add(entry.getKey());
                    it.remove();
                }
            }
            if (duePlayers != null) {
                for (UUID playerId : duePlayers) {
                    ServerPlayer loaded = server.getPlayerList().getPlayer(playerId);
                    if (loaded != null) {
                        resyncPlayerFromHive(loaded);
                    }
                }
            }
        }

        HiveMindData data = this.ctx.data();
        boolean touchPeriodicActivity = (gameTime % ACTIVITY_TOUCH_INTERVAL_TICKS) == 0L;
        long nowEpoch = touchPeriodicActivity ? Instant.now().getEpochSecond() : 0L;

        // Iterate ONLY hives with online members (O(online players) instead of O(all saved hives)).
        for (String hiveId : this.ctx.getActiveHiveIds()) {
            HiveMind hive = data.getIfPresent(hiveId);
            if (hive == null) {
                continue;
            }
            List<ServerPlayer> members = this.ctx.getOnlineMembers(hiveId);
            if (members.isEmpty()) {
                continue;
            }

            if (touchPeriodicActivity) {
                hive.touchActivity(nowEpoch, gameTime);
            }

            List<ServerPlayer> aliveMembers = new ArrayList<>(members.size());
            for (ServerPlayer member : members) {
                member.containerMenu.broadcastChanges();
                ((HiveLivingEntityAccess) member).hivemind$detectEquipmentUpdates();
                member.getAdvancements().flushDirty(member, true);
                if (!member.isDeadOrDying()) {
                    aliveMembers.add(member);
                }
            }

            HiveSettings settings = hive.effectiveSettings();
            if (!aliveMembers.isEmpty() && settings.isFullAffinity()) {
                this.ctx.environmentSync().tickHiveEnvironment(hive, aliveMembers, gameTime, data);
                ServerPlayer rep = aliveMembers.getFirst();
                if (settings.syncEffects()) {
                    hive.snapshotEffectsFrom(rep.getActiveEffects());
                }
                hive.setHealth(rep.getHealth());
                hive.setAbsorption(rep.getAbsorptionAmount());
            }

            boolean underwaterNow = this.ctx.environmentSync().computeHiveUnderwaterState(hive, aliveMembers);
            if (underwaterNow != hive.isAnyMemberUnderwater()) {
                hive.setAnyMemberUnderwater(underwaterNow);
                for (ServerPlayer member : members) {
                    HiveMindNetworking.syncUnderwaterToPlayer(member, settings.underwaterMuffle(), underwaterNow);
                }
            }
        }
        this.ctx.sharedStorage().onEndServerTick();
        this.ctx.inventoryAndAmmo().flushDeferredHeldItemSyncs();
        this.ctx.effectSync().syncTranslucencyIfChanged();
        this.ctx.hiveManagement().onEndServerTick(gameTime);
    }
}
