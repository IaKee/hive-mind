package net.iakee.hivemind.core.service;

import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.core.HivePlayerProgressAccess;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Synchronizes collective sleeping across hive members by placing online members
 * into a safe ground-sleep pose when one member enters a bed and waking them together.
 *
 * <p><strong>Scope &amp; invariants:</strong> Uses {@code syncingGroupSleep} to prevent
 * re-entrant wake cascades and selects wall-free/hazard-free sleeping orientations.
 */
public final class GroundSleepService {
    private final HiveMindContexts.GroundSleep ctx;

    public GroundSleepService(HiveMindContexts.GroundSleep ctx) {
        this.ctx = ctx;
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

        List<ServerPlayer> wokenPlayers = new ArrayList<>();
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

    private static Component joinDisplayNames(List<ServerPlayer> players) {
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
}
