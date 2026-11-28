package net.iakee.hivemind.core.service;

import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveEntityPortalAccess;
import net.iakee.hivemind.core.HiveMind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * Coordinates collective group teleports triggered by Ender Pearls, dimension portals,
 * and End exit credits portals.
 *
 * <p><strong>Scope &amp; invariants:</strong> Guards against re-entrant teleport cascades via
 * {@code syncingGroupTeleport} and skips dead, spectator, disconnected, or cascading-death members.
 */
public final class TeleportService {
    private final HiveMindContexts.Teleport ctx;

    public TeleportService(HiveMindContexts.Teleport ctx) {
        this.ctx = ctx;
    }

    private @Nullable HiveSettings settingsFor(ServerPlayer player) {
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        return hive != null ? hive.effectiveSettings() : null;
    }

    public void onEnderPearlTeleport(ServerPlayer source, ServerLevel targetLevel, Vec3 targetPos) {
        if (this.ctx.isSyncingGroupTeleport()
            || this.ctx.isCascadingDeath()
            || !this.ctx.isAttached(source)
            || source.isDeadOrDying()
            || source.isSpectator()) {
            return;
        }
        HiveSettings settings = settingsFor(source);
        if (settings == null || !settings.sharedEnderPearl()) {
            return;
        }
        teleportHiveMembersTogether(source, targetLevel, targetPos, false, TeleportTransition.DO_NOTHING);
    }

    public void onPortalTeleport(ServerPlayer source, TeleportTransition sourceTransition) {
        if (this.ctx.isSyncingGroupTeleport()
            || this.ctx.isCascadingDeath()
            || !this.ctx.isAttached(source)
            || source.isDeadOrDying()
            || source.isSpectator()) {
            return;
        }
        HiveSettings settings = settingsFor(source);
        if (settings == null || !settings.sharedPortals()) {
            return;
        }
        ServerLevel targetLevel = source.level();
        Vec3 targetPos = source.position();
        TeleportTransition.PostTeleportTransition post =
            TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET);
        teleportHiveMembersTogether(source, targetLevel, targetPos, true, post);
    }

    public void onEndCreditsPortalTriggered(ServerPlayer source) {
        if (this.ctx.isSyncingGroupTeleport()
            || this.ctx.isCascadingDeath()
            || !this.ctx.isAttached(source)
            || source.isDeadOrDying()
            || source.isSpectator()) {
            return;
        }
        HiveSettings settings = settingsFor(source);
        if (settings == null || !settings.sharedPortals()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        if (hiveId == null) {
            return;
        }

        this.ctx.setSyncingGroupTeleport(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == source
                    || other.isRemoved()
                    || other.isDeadOrDying()
                    || other.isSpectator()
                    || other.wonGame
                    || other.connection == null
                    || !other.connection.isAcceptingMessages()) {
                    continue;
                }
                if (other.level().dimension() == Level.END) {
                    if (other.isSleeping()) {
                        other.stopSleeping();
                    }
                    ((HiveEntityPortalAccess) other).hivemind$setPortalProcess(null);
                    other.setPortalCooldown();
                    if (!other.seenCredits) {
                        other.showEndCredits();
                    } else {
                        TeleportTransition respawn = other.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING);
                        ServerPlayer teleported = other.teleport(respawn);
                        if (teleported != null) {
                            teleported.resetFallDistance();
                            teleported.resetCurrentImpulseContext();
                        }
                    }
                }
            }
        } finally {
            this.ctx.setSyncingGroupTeleport(false);
        }
    }

    private void teleportHiveMembersTogether(
        ServerPlayer source,
        ServerLevel targetLevel,
        Vec3 targetPos,
        boolean portalCooldown,
        TeleportTransition.PostTeleportTransition postTransition
    ) {
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        if (hiveId == null) {
            return;
        }

        this.ctx.setSyncingGroupTeleport(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == source
                    || other.isRemoved()
                    || other.isDeadOrDying()
                    || other.isSpectator()
                    || other.connection == null
                    || !other.connection.isAcceptingMessages()) {
                    continue;
                }
                if (other.isSleeping()) {
                    other.stopSleeping();
                }
                if (portalCooldown) {
                    ((HiveEntityPortalAccess) other).hivemind$setPortalProcess(null);
                    other.setPortalCooldown();
                }
                TeleportTransition transition = new TeleportTransition(
                    targetLevel,
                    targetPos,
                    Vec3.ZERO,
                    other.getYRot(),
                    other.getXRot(),
                    Set.of(),
                    postTransition
                );
                ServerPlayer teleported = other.teleport(transition);
                if (teleported != null) {
                    teleported.resetFallDistance();
                    teleported.resetCurrentImpulseContext();
                }
            }
        } finally {
            this.ctx.setSyncingGroupTeleport(false);
        }
    }
}
