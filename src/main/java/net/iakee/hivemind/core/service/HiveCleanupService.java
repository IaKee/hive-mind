package net.iakee.hivemind.core.service;

import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.PersonalInventoryState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Evaluates retention rules and executes dry-run or destructive cleanup of orphaned team hives,
 * inactive empty team hives, and stale offline personal inventory states.
 *
 * <p><strong>Scope &amp; invariants:</strong> Never removes the default {@code world} hive,
 * any hive with online members, or personal state belonging to currently online players.
 */
public final class HiveCleanupService {
    public static final int DEFAULT_ORPHAN_RETENTION_DAYS = 0;
    public static final int DEFAULT_INACTIVE_RETENTION_DAYS = 30;

    private final HiveMindContexts.HiveCleanup ctx;

    public HiveCleanupService(HiveMindContexts.HiveCleanup ctx) {
        this.ctx = ctx;
    }

    public record CleanupReport(
        List<String> orphanedTeamHives,
        List<String> inactiveEmptyTeamHives,
        List<UUID> stalePersonalStates,
        boolean dryRun
    ) {
        public int totalCount() {
            return this.orphanedTeamHives.size()
                + this.inactiveEmptyTeamHives.size()
                + this.stalePersonalStates.size();
        }
    }

    public static final class CleanupPolicy {
        private static final long SECONDS_PER_DAY = 86_400L;

        private CleanupPolicy() {
        }

        public static boolean isOrphanedTeamEligible(
            HiveMind hive,
            boolean teamMissingOnScoreboard,
            boolean hasOnlineMembers,
            long nowEpochSeconds,
            int orphanRetentionDays
        ) {
            return isOrphanedTeamEligible(
                hive.getId(),
                hive.isOrphaned(),
                hive.getOrphanedEpoch(),
                hive.getLastActiveEpoch(),
                teamMissingOnScoreboard,
                hasOnlineMembers,
                nowEpochSeconds,
                orphanRetentionDays
            );
        }

        public static boolean isOrphanedTeamEligible(
            String hiveId,
            boolean orphaned,
            long orphanedEpoch,
            long lastActiveEpoch,
            boolean teamMissingOnScoreboard,
            boolean hasOnlineMembers,
            long nowEpochSeconds,
            int orphanRetentionDays
        ) {
            if (!hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX) || hasOnlineMembers) {
                return false;
            }
            if (!orphaned && !teamMissingOnScoreboard) {
                return false;
            }
            if (orphanRetentionDays <= 0) {
                return true;
            }
            long refEpoch = orphanedEpoch > 0L ? orphanedEpoch : lastActiveEpoch;
            return refEpoch > 0L && (nowEpochSeconds - refEpoch) >= (long) orphanRetentionDays * SECONDS_PER_DAY;
        }

        public static boolean isInactiveEmptyTeamEligible(
            HiveMind hive,
            @Nullable PlayerTeam scoreboardTeam,
            boolean hasOnlineMembers,
            long nowEpochSeconds,
            int inactiveRetentionDays
        ) {
            return isInactiveEmptyTeamEligible(
                hive.getId(),
                hive.isOrphaned(),
                hive.getLastActiveEpoch(),
                scoreboardTeam != null,
                scoreboardTeam != null && scoreboardTeam.getPlayers().isEmpty(),
                hasOnlineMembers,
                nowEpochSeconds,
                inactiveRetentionDays
            );
        }

        public static boolean isInactiveEmptyTeamEligible(
            String hiveId,
            boolean orphaned,
            long lastActiveEpoch,
            boolean scoreboardTeamExists,
            boolean scoreboardTeamEmpty,
            boolean hasOnlineMembers,
            long nowEpochSeconds,
            int inactiveRetentionDays
        ) {
            if (!hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)
                || hasOnlineMembers
                || orphaned
                || !scoreboardTeamExists
                || !scoreboardTeamEmpty
                || inactiveRetentionDays <= 0) {
                return false;
            }
            return lastActiveEpoch > 0L && (nowEpochSeconds - lastActiveEpoch) >= (long) inactiveRetentionDays * SECONDS_PER_DAY;
        }

        public static boolean isPersonalStateEligible(
            PersonalInventoryState state,
            boolean isOnline,
            long nowEpochSeconds,
            int inactiveRetentionDays
        ) {
            return isPersonalStateEligible(state.isEmpty(), state.getLastActiveEpoch(), isOnline, nowEpochSeconds, inactiveRetentionDays);
        }

        public static boolean isPersonalStateEligible(
            boolean empty,
            long lastActiveEpoch,
            boolean isOnline,
            long nowEpochSeconds,
            int inactiveRetentionDays
        ) {
            if (isOnline) {
                return false;
            }
            if (empty) {
                return true;
            }
            if (inactiveRetentionDays <= 0) {
                return false;
            }
            return lastActiveEpoch > 0L && (nowEpochSeconds - lastActiveEpoch) >= (long) inactiveRetentionDays * SECONDS_PER_DAY;
        }
    }

    public CleanupReport inspectCleanup(int orphanRetentionDays, int inactiveRetentionDays) {
        return runCleanup(orphanRetentionDays, inactiveRetentionDays, true);
    }

    public CleanupReport executeCleanup(int orphanRetentionDays, int inactiveRetentionDays) {
        return runCleanup(orphanRetentionDays, inactiveRetentionDays, false);
    }

    private CleanupReport runCleanup(int orphanRetentionDays, int inactiveRetentionDays, boolean dryRun) {
        HiveMindData data = this.ctx.data();
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        long nowEpoch = Instant.now().getEpochSecond();

        List<String> orphanedTargets = new ArrayList<>();
        List<String> inactiveEmptyTargets = new ArrayList<>();
        List<UUID> stalePersonalTargets = new ArrayList<>();

        for (HiveMind hive : data.getAll()) {
            String hiveId = hive.getId();
            if (!hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
                continue;
            }
            boolean hasOnlineMembers = !this.ctx.getOnlineMembers(hiveId).isEmpty();
            String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
            PlayerTeam scoreboardTeam = scoreboard.getPlayerTeam(teamName);
            boolean missingTeam = scoreboardTeam == null;

            if (CleanupPolicy.isOrphanedTeamEligible(hive, missingTeam, hasOnlineMembers, nowEpoch, orphanRetentionDays)) {
                orphanedTargets.add(hiveId);
            } else if (CleanupPolicy.isInactiveEmptyTeamEligible(hive, scoreboardTeam, hasOnlineMembers, nowEpoch, inactiveRetentionDays)) {
                inactiveEmptyTargets.add(hiveId);
            }
        }

        for (Map.Entry<UUID, PersonalInventoryState> entry : data.getPersonalInventoriesView().entrySet()) {
            UUID playerId = entry.getKey();
            boolean isOnline = server.getPlayerList().getPlayer(playerId) != null;
            if (CleanupPolicy.isPersonalStateEligible(entry.getValue(), isOnline, nowEpoch, inactiveRetentionDays)) {
                stalePersonalTargets.add(playerId);
            }
        }

        if (!dryRun) {
            for (String hiveId : orphanedTargets) {
                data.removeHive(hiveId);
            }
            for (String hiveId : inactiveEmptyTargets) {
                data.removeHive(hiveId);
            }
            for (UUID playerId : stalePersonalTargets) {
                data.removePersonalState(playerId);
            }
        }

        return new CleanupReport(
            List.copyOf(orphanedTargets),
            List.copyOf(inactiveEmptyTargets),
            List.copyOf(stalePersonalTargets),
            dryRun
        );
    }
}
