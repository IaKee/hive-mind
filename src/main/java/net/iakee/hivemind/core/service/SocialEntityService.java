package net.iakee.hivemind.core.service;

import net.iakee.hivemind.core.HiveFoxAccess;
import net.iakee.hivemind.core.HiveMerchantMenuAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveVillagerAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Handles entity-level social relations bound to a Hive Mind: shared villager gossip/trade
 * reputation UUIDs, offline zombie villager cure credit, open merchant price refreshes,
 * and friendly-pet targeting exclusions across hive members.
 */
public final class SocialEntityService {
    private final HiveMindContexts.SocialEntity ctx;

    public SocialEntityService(HiveMindContexts.SocialEntity ctx) {
        this.ctx = ctx;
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
