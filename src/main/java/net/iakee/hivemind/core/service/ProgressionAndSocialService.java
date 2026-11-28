package net.iakee.hivemind.core.service;

import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveEnchantmentMenuAccess;
import net.iakee.hivemind.core.HiveFoxAccess;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMerchantMenuAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HivePlayerProgressAccess;
import net.iakee.hivemind.core.HiveVillagerAccess;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Synchronizes XP, enchantment seed, respawn points, advancements, recipes,
 * villager reputation/trading prices, and friendly pet targeting.
 */
public final class ProgressionAndSocialService {
    private final HiveMindContexts.ProgressionSocial ctx;

    public ProgressionAndSocialService(HiveMindContexts.ProgressionSocial ctx) {
        this.ctx = ctx;
    }

    public int scaleExperiencePoints(ServerPlayer player, int rawPoints) {
        if (this.ctx.isSyncingExperience() || rawPoints <= 0 || !this.ctx.isAttached(player)) {
            return rawPoints;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return rawPoints;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return rawPoints;
        }
        float weight = hive.effectiveSettings().xpWeight();
        int denominator = this.ctx.getHungerScaleDenominator(hiveId);
        if (hive.getXpRemainder() <= 0.0D && Float.compare(weight, 1.0F) == 0 && denominator == 1) {
            return rawPoints;
        }
        double scaled = ((double) weight * (double) rawPoints) / (double) denominator;
        double total = hive.getXpRemainder() + scaled;
        int whole = Mth.floor(total + HiveMindContexts.FRACTIONAL_EPSILON);
        hive.setXpRemainder(Math.max(0.0D, total - whole));
        this.ctx.data().setDirty();
        return whole;
    }

    public int scaleExperienceLevels(ServerPlayer player, int rawLevels) {
        if (this.ctx.isSyncingExperience() || rawLevels <= 0 || !this.ctx.isAttached(player)) {
            return rawLevels;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return rawLevels;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return rawLevels;
        }
        float weight = hive.effectiveSettings().xpWeight();
        int denominator = this.ctx.getHungerScaleDenominator(hiveId);
        if (hive.getXpLevelRemainder() <= 0.0D && Float.compare(weight, 1.0F) == 0 && denominator == 1) {
            return rawLevels;
        }
        double scaled = ((double) weight * (double) rawLevels) / (double) denominator;
        double total = hive.getXpLevelRemainder() + scaled;
        int whole = Mth.floor(total + HiveMindContexts.FRACTIONAL_EPSILON);
        hive.setXpLevelRemainder(Math.max(0.0D, total - whole));
        this.ctx.data().setDirty();
        return whole;
    }

    public void onExperienceChanged(ServerPlayer source) {
        if (this.ctx.isSyncingExperience()
            || this.ctx.isCascadingDeath()
            || !this.ctx.isAttached(source)
            || source.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.setExperience(source.experienceLevel, source.totalExperience, source.experienceProgress);
        this.ctx.data().setDirty();

        this.ctx.setSyncingExperience(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.experienceLevel = source.experienceLevel;
                other.totalExperience = source.totalExperience;
                other.experienceProgress = source.experienceProgress;
                other.connection.send(new ClientboundSetExperiencePacket(
                    other.experienceProgress,
                    other.totalExperience,
                    other.experienceLevel
                ));
            }
        } finally {
            this.ctx.setSyncingExperience(false);
        }
    }

    public int getEnchantmentSeed(ServerPlayer player) {
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        return hive != null ? hive.getEnchantmentSeed() : 0;
    }

    public void onEnchantmentPerformed(ServerPlayer source) {
        onExperienceChanged(source);
        if (!this.ctx.isAttached(source) || source.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        int nextSeed = hive.advanceEnchantmentSeed();
        this.ctx.data().setDirty();

        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            ((HivePlayerProgressAccess) member).hivemind$setEnchantmentSeed(nextSeed);
            if (member.containerMenu instanceof HiveEnchantmentMenuAccess enchantMenu && !enchantMenu.hivemind$isInClick()) {
                enchantMenu.hivemind$refreshSeed(nextSeed);
            }
        }
    }

    public void onRespawnPositionChanged(
        ServerPlayer source,
        ServerPlayer.@Nullable RespawnConfig respawnConfig,
        boolean showMessage
    ) {
        if (this.ctx.isSyncingRespawn() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.setRespawnConfig(respawnConfig);
        this.ctx.data().setDirty();

        this.ctx.setSyncingRespawn(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.setRespawnPosition(respawnConfig, showMessage);
            }
        } finally {
            this.ctx.setSyncingRespawn(false);
        }
    }

    private static void startGroundSleep(ServerPlayer player) {
        if (player.isPassenger()) {
            player.stopRiding();
        }
        if (player.isUsingItem()) {
            player.stopUsingItem();
        }
        if (player.isFallFlying()) {
            player.stopFallFlying();
        }

        Direction orientation = findGroundSleepOrientation(player);
        ((HiveLivingEntityAccess) player).hivemind$setGroundSleeping(true, orientation);
        ((HivePlayerProgressAccess) player).hivemind$setSleepCounter(0);
        player.setPose(Pose.SLEEPING);
        player.setSleepingPos(player.blockPosition());
        player.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
        HiveMindNetworking.sendGroundSleepUpdate(player, true, orientation);
        player.level().updateSleepingPlayerList();
    }

    public static Direction findGroundSleepOrientation(ServerPlayer player) {
        ServerLevel level = player.level();
        Direction preferred = Direction.fromYRot(player.getYRot()).getOpposite();
        if (preferred.getAxis() == Direction.Axis.Y) {
            preferred = Direction.NORTH;
        }
        Direction[] directions = {
            preferred,
            preferred.getClockWise(),
            preferred.getCounterClockWise(),
            preferred.getOpposite()
        };

        double headX = player.getX();
        double floorY = player.getY();
        double sleepY = floorY + 0.125D;
        double headZ = player.getZ();

        for (Direction dir : directions) {
            if (isSleepPoseWallFree(level, player, headX, sleepY, headZ, dir)
                && hasSafeFloorSupport(level, player, headX, floorY, headZ, dir)) {
                return dir;
            }
        }
        for (Direction dir : directions) {
            if (isSleepPoseWallFree(level, player, headX, sleepY, headZ, dir)) {
                return dir;
            }
        }
        return preferred;
    }

    private static boolean isSleepPoseWallFree(
        ServerLevel level,
        ServerPlayer player,
        double headX,
        double sleepY,
        double headZ,
        Direction orientation
    ) {
        Direction towardFeet = orientation.getOpposite();
        double footX = headX + towardFeet.getStepX() * 1.35D;
        double footZ = headZ + towardFeet.getStepZ() * 1.35D;
        double minX = Math.min(headX, footX) - 0.25D;
        double maxX = Math.max(headX, footX) + 0.25D;
        double minZ = Math.min(headZ, footZ) - 0.25D;
        double maxZ = Math.max(headZ, footZ) + 0.25D;
        AABB bodyBox = new AABB(minX, sleepY, minZ, maxX, sleepY + 0.45D, maxZ);
        return level.noBlockCollision(player, bodyBox);
    }

    public void onPlayerStartedSleeping(ServerPlayer source) {
        if (this.ctx.isSyncingGroupSleep()
            || !this.ctx.isAttached(source)
            || source.isRemoved()
            || source.isDeadOrDying()
            || source.isSpectator()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        if (hiveId == null) {
            return;
        }

        this.ctx.setSyncingGroupSleep(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == source
                    || other.isRemoved()
                    || other.isDeadOrDying()
                    || other.isSpectator()
                    || other.isSleeping()
                    || other.connection == null
                    || !other.connection.isAcceptingMessages()) {
                    continue;
                }
                startGroundSleep(other);
            }
        } finally {
            this.ctx.setSyncingGroupSleep(false);
        }
    }

    public void onPlayerStoppedSleeping(ServerPlayer source, boolean forcefulWakeUp, boolean updateLevelList) {
        if (this.ctx.isSyncingGroupSleep() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        if (hiveId == null) {
            return;
        }
        if (!updateLevelList) {
            if (forcefulWakeUp) {
                for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
                    if (member != source
                        && member.isSleeping()
                        && !((HiveLivingEntityAccess) member).hivemind$isGroundSleeping()) {
                        return;
                    }
                }
            }
            this.ctx.setSyncingGroupSleep(true);
            try {
                for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                    if (other == source || other.isRemoved() || !other.isSleeping()) {
                        continue;
                    }
                    if (((HiveLivingEntityAccess) other).hivemind$isGroundSleeping()) {
                        other.stopSleepInBed(forcefulWakeUp, forcefulWakeUp);
                    }
                }
            } finally {
                this.ctx.setSyncingGroupSleep(false);
            }
            return;
        }

        java.util.List<ServerPlayer> wokenPlayers = new java.util.ArrayList<>();
        this.ctx.setSyncingGroupSleep(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source || other.isRemoved() || !other.isSleeping()) {
                    continue;
                }
                other.stopSleepInBed(forcefulWakeUp, true);
                if (!other.isSleeping()) {
                    wokenPlayers.add(other);
                }
            }
        } finally {
            this.ctx.setSyncingGroupSleep(false);
        }

        if (!wokenPlayers.isEmpty() && (forcefulWakeUp || source.level().isDarkOutside())) {
            Component wokenNames = joinDisplayNames(wokenPlayers);
            String key = wokenPlayers.size() == 1 ? "hivemind.sleep.woke_up" : "hivemind.sleep.woke_up.plural";
            Component message = HiveMindLang.translatable(key, wokenNames, source.getDisplayName());
            for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
                if (!member.isRemoved() && member.connection != null) {
                    member.sendSystemMessage(HiveMindLang.localizeForPlayer(message, member));
                }
            }
        }
    }

    private static Component joinDisplayNames(java.util.List<ServerPlayer> players) {
        if (players.size() == 1) {
            return players.getFirst().getDisplayName();
        }
        if (players.size() == 2) {
            return HiveMindLang.translatable("death.hivemind.list.two", players.get(0).getDisplayName(), players.get(1).getDisplayName());
        }
        Component combined = players.getFirst().getDisplayName();
        for (int i = 1; i < players.size() - 1; i++) {
            combined = HiveMindLang.translatable("death.hivemind.list.sep", combined, players.get(i).getDisplayName());
        }
        return HiveMindLang.translatable("death.hivemind.list.end", combined, players.getLast().getDisplayName());
    }

    private static boolean hasSafeFloorSupport(
        ServerLevel level,
        ServerPlayer player,
        double headX,
        double floorY,
        double headZ,
        Direction orientation
    ) {
        Direction towardFeet = orientation.getOpposite();
        double footX = headX + towardFeet.getStepX() * 1.25D;
        double footZ = headZ + towardFeet.getStepZ() * 1.25D;
        BlockPos headBlock = BlockPos.containing(headX, floorY + 0.05D, headZ);
        BlockPos footBlock = BlockPos.containing(footX, floorY + 0.05D, footZ);
        if (isHazardousBlock(level, headBlock) || isHazardousBlock(level, footBlock)) {
            return false;
        }
        AABB headFloorBox = new AABB(headX - 0.15D, floorY - 0.25D, headZ - 0.15D, headX + 0.15D, floorY + 0.02D, headZ + 0.15D);
        AABB footFloorBox = new AABB(footX - 0.15D, floorY - 0.25D, footZ - 0.15D, footX + 0.15D, floorY + 0.02D, footZ + 0.15D);
        return !level.noBlockCollision(player, headFloorBox) && !level.noBlockCollision(player, footFloorBox);
    }

    private static boolean isHazardousBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getFluidState().is(FluidTags.LAVA)
            || state.is(BlockTags.FIRE)
            || state.is(Blocks.MAGMA_BLOCK)
            || state.is(Blocks.CACTUS)
            || state.is(Blocks.SWEET_BERRY_BUSH)
            || state.is(Blocks.CAMPFIRE)
            || state.is(Blocks.SOUL_CAMPFIRE)) {
            return true;
        }
        BlockState below = level.getBlockState(pos.below());
        return below.getFluidState().is(FluidTags.LAVA)
            || below.is(Blocks.MAGMA_BLOCK)
            || below.is(BlockTags.FIRE);
    }

    public void onAdvancementAwarded(ServerPlayer source, AdvancementHolder holder, String criterion) {
        if (this.ctx.isSyncingAdvancements() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null || !hive.effectiveSettings().syncAdvancements()) {
            return;
        }

        hive.grantAdvancementCriterion(holder, criterion);
        this.ctx.data().setDirty();

        this.ctx.setSyncingAdvancements(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getAdvancements().award(holder, criterion);
            }
        } finally {
            this.ctx.setSyncingAdvancements(false);
        }
    }

    public void onAdvancementRevoked(ServerPlayer source, AdvancementHolder holder, String criterion) {
        if (this.ctx.isSyncingAdvancements() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null || !hive.effectiveSettings().syncAdvancements()) {
            return;
        }

        hive.revokeAdvancementCriterion(holder, criterion);
        this.ctx.data().setDirty();

        this.ctx.setSyncingAdvancements(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getAdvancements().revoke(holder, criterion);
            }
        } finally {
            this.ctx.setSyncingAdvancements(false);
        }
    }

    public void onRecipesAdded(ServerPlayer source, Collection<RecipeHolder<?>> recipes) {
        if (this.ctx.isSyncingRecipes() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.addRecipes(recipes);
        this.ctx.data().setDirty();

        this.ctx.setSyncingRecipes(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getRecipeBook().addRecipes(recipes, other);
            }
        } finally {
            this.ctx.setSyncingRecipes(false);
        }
    }

    public void onRecipesRemoved(ServerPlayer source, Collection<RecipeHolder<?>> recipes) {
        if (this.ctx.isSyncingRecipes() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.removeRecipes(recipes);
        this.ctx.data().setDirty();

        this.ctx.setSyncingRecipes(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getRecipeBook().removeRecipes(recipes, other);
            }
        } finally {
            this.ctx.setSyncingRecipes(false);
        }
    }

    public static UUID getHiveReputationUuid(String hiveId) {
        return UUID.nameUUIDFromBytes(("hivemind:hive_reputation:" + hiveId).getBytes(StandardCharsets.UTF_8));
    }

    public UUID resolveReputationTargetUuid(@Nullable Entity entity, UUID fallback) {
        if (entity instanceof ServerPlayer player && this.ctx.isAttached(player)) {
            String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
            if (hiveId != null) {
                return getHiveReputationUuid(hiveId);
            }
        }
        return fallback;
    }

    public boolean areSameHive(@Nullable Entity first, @Nullable Entity second) {
        if (!(first instanceof ServerPlayer playerA) || !(second instanceof ServerPlayer playerB)) {
            return false;
        }
        if (!this.ctx.isAttached(playerA) || !this.ctx.isAttached(playerB)) {
            return false;
        }
        String hiveA = this.ctx.getAttachedHiveId(playerA.getUUID());
        return hiveA != null && hiveA.equals(this.ctx.getAttachedHiveId(playerB.getUUID()));
    }

    public void applyOfflineZombieVillagerCure(UUID starterUuid, Villager villager) {
        String hiveId = resolvePlayerHiveIdByUuid(starterUuid);
        if (hiveId == null) {
            return;
        }
        UUID hiveRepUuid = getHiveReputationUuid(hiveId);
        villager.getGossips().add(hiveRepUuid, GossipType.MAJOR_POSITIVE, 20);
        villager.getGossips().add(hiveRepUuid, GossipType.MINOR_POSITIVE, 25);
        if (villager.getTradingPlayer() instanceof ServerPlayer tradingPlayer
            && this.ctx.isAttached(tradingPlayer)
            && hiveId.equals(this.ctx.getAttachedHiveId(tradingPlayer.getUUID()))) {
            ((HiveVillagerAccess) villager).hivemind$updateSpecialPrices(tradingPlayer);
        }
    }

    public void refreshOpenMerchantPricesForHive(String hiveId) {
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            if (member.containerMenu instanceof MerchantMenu
                && member.containerMenu instanceof HiveMerchantMenuAccess merchantAccess
                && merchantAccess.hivemind$getTrader() instanceof Villager villager
                && villager.getTradingPlayer() == member) {
                ((HiveVillagerAccess) villager).hivemind$updateSpecialPrices(member);
            }
        }
    }

    public boolean shouldPreventPetAttack(LivingEntity attacker, @Nullable LivingEntity target) {
        if (target == null) {
            return false;
        }
        Set<String> petHiveIds = resolvePetHiveIds(attacker);
        if (petHiveIds.isEmpty()) {
            return false;
        }

        if (target instanceof ServerPlayer targetPlayer && this.ctx.isAttached(targetPlayer)) {
            String targetHiveId = this.ctx.getAttachedHiveId(targetPlayer.getUUID());
            if (targetHiveId != null && petHiveIds.contains(targetHiveId)) {
                HiveMind hive = this.ctx.data().getIfPresent(targetHiveId);
                return hive == null || hive.effectiveSettings().friendlyPets();
            }
            return false;
        }

        if (target instanceof OwnableEntity || target instanceof Fox) {
            Set<String> targetHiveIds = resolvePetHiveIds(target);
            for (String targetHiveId : targetHiveIds) {
                if (petHiveIds.contains(targetHiveId)) {
                    HiveMind hive = this.ctx.data().getIfPresent(targetHiveId);
                    if (hive == null || hive.effectiveSettings().friendlyPets()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Set<String> resolvePetHiveIds(Entity entity) {
        if (entity instanceof OwnableEntity ownable) {
            EntityReference<LivingEntity> ownerRef = ownable.getOwnerReference();
            if (ownerRef == null) {
                return Set.of();
            }
            String hiveId = resolvePlayerHiveIdByUuid(ownerRef.getUUID());
            return hiveId != null ? Set.of(hiveId) : Set.of();
        }
        if (entity instanceof Fox && entity instanceof HiveFoxAccess foxAccess) {
            Set<String> result = new HashSet<>();
            foxAccess.hivemind$getTrustedEntities().forEach(ref -> {
                String hiveId = resolvePlayerHiveIdByUuid(ref.getUUID());
                if (hiveId != null) {
                    result.add(hiveId);
                }
            });
            return result;
        }
        return Set.of();
    }

    private @Nullable String resolvePlayerHiveIdByUuid(UUID playerUuid) {
        String activeHive = this.ctx.getAttachedHiveId(playerUuid);
        if (activeHive != null) {
            return activeHive;
        }
        String knownHive = this.ctx.getKnownHiveId(playerUuid);
        if (knownHive != null) {
            return knownHive;
        }
        MinecraftServer server = this.ctx.server();
        Optional<NameAndId> cached = server.services().nameToIdCache().get(playerUuid);
        if (cached.isPresent()) {
            PlayerTeam team = server.getScoreboard().getPlayersTeam(cached.get().name());
            return team != null ? HiveMindData.TEAM_HIVE_PREFIX + team.getName() : HiveMindData.DEFAULT_HIVE_ID;
        }
        return null;
    }
}
