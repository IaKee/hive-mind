package net.iakee.hivemind.core.service;

import net.iakee.hivemind.command.HiveMindCommand;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.network.HiveMindHiveActionPayload;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Server-authoritative Hive group management, invitations, offline-persistent leadership,
 * and per-hive sharing authority enforcement.
 */
public final class HiveManagementService {
    public static final String WORLD_DISPLAY_NAME = "world";
    private static final Pattern VALID_TEAM_NAME = Pattern.compile("^[a-zA-Z0-9_.+-]{1,32}$");
    static final int MAX_FAILED_PASSWORD_ATTEMPTS = 3;
    static final long BASE_PASSWORD_COOLDOWN_MS = 5_000L;
    static final long MAX_PASSWORD_COOLDOWN_MS = 60_000L;
    static final long RATE_LIMIT_NOTICE_INTERVAL_MS = 2_000L;

    private final HiveMindContexts.TeamLifecycle ctx;
    private final PasswordRateLimiter passwordRateLimiter = new PasswordRateLimiter(System::currentTimeMillis);

    public HiveManagementService(HiveMindContexts.TeamLifecycle ctx) {
        this.ctx = ctx;
    }

    public void resetTransientState() {
        this.passwordRateLimiter.clear();
    }

    public static String displayName(String hiveId) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return WORLD_DISPLAY_NAME;
        }
        if (hiveId != null && hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        }
        return hiveId != null ? hiveId : WORLD_DISPLAY_NAME;
    }

    public static @Nullable String normalizeTeamName(@Nullable String rawName) {
        if (rawName == null) {
            return null;
        }
        String trimmed = rawName.trim();
        if (!VALID_TEAM_NAME.matcher(trimmed).matches()) {
            return null;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(lower) || WORLD_DISPLAY_NAME.equals(lower)) {
            return null;
        }
        return trimmed;
    }

    public boolean canManageHive(ServerPlayer actor, HiveMind hive) {
        if (hive.isWorldDefaultHive()) {
            return HiveMindCommand.canUseCommands(actor);
        }
        return hive.isLeader(actor.getUUID()) || HiveMindCommand.canUseCommands(actor);
    }

    public boolean canEditHiveSettings(ServerPlayer actor, HiveMind hive) {
        return canManageHive(actor, hive);
    }

    public void handleCreateHive(
        ServerPlayer player,
        String rawName,
        HivePrivacyMode privacyMode,
        String password
    ) {
        String teamName = normalizeTeamName(rawName);
        if (teamName == null) {
            sendError(player, "hivemind.gui.error.invalid_name");
            return;
        }
        HivePrivacyMode mode = privacyMode != null ? privacyMode : HivePrivacyMode.OPEN;
        String safePassword = password != null ? password : "";
        if (mode == HivePrivacyMode.PASSWORD && safePassword.isBlank()) {
            sendError(player, "hivemind.gui.error.password_required");
            return;
        }

        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        if (scoreboard.getPlayerTeam(teamName) != null) {
            sendError(player, "hivemind.gui.error.name_taken", teamName);
            return;
        }

        String oldHiveId = this.ctx.resolvePlayerHiveId(player);
        if (!ensureCanDepart(player, oldHiveId)) {
            return;
        }
        HiveMindData data = this.ctx.data();
        String newHiveId = HiveMindData.TEAM_HIVE_PREFIX + teamName;

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            cleanupOrTransferBeforeDeparture(oldHiveId, player, scoreboard, data);

            HiveMind stale = data.getIfPresent(newHiveId);
            if (stale != null && stale.isOrphaned()) {
                data.removeHive(newHiveId);
            }

            HiveMind newHive = data.getOrCreate(newHiveId);
            newHive.markInitializedEmpty();
            newHive.setManaged(true);
            newHive.setLeader(player.getUUID(), player.getGameProfile().name());
            newHive.setPrivacyMode(mode);
            newHive.setPassword(mode == HivePrivacyMode.PASSWORD ? safePassword : "");
            newHive.setCustomSettings(true);
            newHive.setSettings(HiveMindConfig.toHiveSettings());
            newHive.recordKnownMember(player.getUUID(), player.getGameProfile().name());
            newHive.touchActivity(Instant.now().getEpochSecond(), server.overworld().getGameTime());

            PlayerTeam team = scoreboard.addPlayerTeam(teamName);
            scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
            clearPendingInvite(player.getUUID(), newHiveId);
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.created", teamName);
        syncStateToAll();
    }

    public void handleJoinHive(ServerPlayer player, String targetHiveId, String password) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            handleLeaveHive(player);
            return;
        }
        if (targetHiveId == null || !targetHiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            sendError(player, "hivemind.gui.error.hive_not_found");
            return;
        }
        String teamName = targetHiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam targetTeam = scoreboard.getPlayerTeam(teamName);
        HiveMindData data = this.ctx.data();
        HiveMind targetHive = data.getIfPresent(targetHiveId);
        if (targetTeam == null) {
            sendError(player, "hivemind.gui.error.hive_not_found");
            return;
        }
        if (targetHive == null) {
            targetHive = data.getOrCreate(targetHiveId);
            targetHive.markInitializedEmpty();
        }

        String currentHiveId = this.ctx.resolvePlayerHiveId(player);
        if (targetHiveId.equals(currentHiveId)) {
            syncStateToPlayer(player);
            return;
        }

        boolean isAdmin = HiveMindCommand.canUseCommands(player);
        if (!isAdmin && !targetHive.isManaged()) {
            sendError(player, "hivemind.gui.error.unmanaged_team", displayName(targetHiveId));
            syncStateToPlayer(player);
            return;
        }
        if (!ensureCanDepart(player, currentHiveId)) {
            return;
        }
        boolean isLeader = targetHive.isLeader(player.getUUID());
        boolean hasInvite = hasPendingInvite(player.getUUID(), targetHiveId);
        if (!isAdmin && !isLeader && !hasInvite) {
            HivePrivacyMode mode = targetHive.getPrivacyMode();
            if (mode == HivePrivacyMode.INVITE_ONLY) {
                sendError(player, "hivemind.gui.error.invite_required", displayName(targetHiveId));
                return;
            }
            if (mode == HivePrivacyMode.PASSWORD) {
                long remainingMs = this.passwordRateLimiter.remainingCooldownMs(player.getUUID());
                if (remainingMs > 0L) {
                    if (this.passwordRateLimiter.shouldNotifyRateLimit(player.getUUID())) {
                        long remainingSec = Math.max(1L, (remainingMs + 999L) / 1000L);
                        sendError(player, "hivemind.gui.error.password_rate_limited", remainingSec);
                    }
                    return;
                }
                if (!targetHive.matchesPassword(password)) {
                    long cooldownMs = this.passwordRateLimiter.recordFailure(player.getUUID());
                    if (cooldownMs > 0L) {
                        long remainingSec = Math.max(1L, (cooldownMs + 999L) / 1000L);
                        sendError(player, "hivemind.gui.error.password_rate_limited", remainingSec);
                    } else {
                        sendError(player, "hivemind.gui.error.wrong_password");
                    }
                    return;
                }
                this.passwordRateLimiter.recordSuccess(player.getUUID());
            }
        }

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
            scoreboard.addPlayerToTeam(player.getScoreboardName(), targetTeam);
            targetHive.recordKnownMember(player.getUUID(), player.getGameProfile().name());
            clearPendingInvite(player.getUUID(), targetHiveId);
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.joined", displayName(targetHiveId));
        syncStateToAll();
    }

    public void handleLeaveHive(ServerPlayer player) {
        String currentHiveId = this.ctx.resolvePlayerHiveId(player);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId)) {
            syncStateToPlayer(player);
            return;
        }
        if (!ensureCanDepart(player, currentHiveId)) {
            return;
        }

        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
            PlayerTeam currentTeam = player.getTeam();
            if (currentTeam != null) {
                scoreboard.removePlayerFromTeam(player.getScoreboardName(), currentTeam);
                if (currentTeam.getPlayers().isEmpty()) {
                    scoreboard.removePlayerTeam(currentTeam);
                    data.removeHive(currentHiveId);
                }
            }
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.left_to_world", displayName(currentHiveId));
        syncStateToAll();
    }

    public void handleHiveAction(ServerPlayer actor, HiveMindHiveActionPayload payload) {
        HiveMindHiveActionPayload.Action action = payload.action();
        if (action == null) {
            return;
        }
        switch (action) {
            case LEAVE -> handleLeaveHive(actor);
            case ACCEPT_INVITE -> {
                if (hasPendingInvite(actor.getUUID(), payload.targetHiveId())) {
                    if (!ensureCanDepart(actor, this.ctx.resolvePlayerHiveId(actor))) {
                        return;
                    }
                    clearPendingInvite(actor.getUUID(), payload.targetHiveId());
                    forceJoinFromInvite(actor, payload.targetHiveId());
                } else {
                    sendError(actor, "hivemind.gui.error.invite_expired");
                    syncStateToPlayer(actor);
                }
            }
            case DECLINE_INVITE -> {
                clearPendingInvite(actor.getUUID(), payload.targetHiveId());
                syncStateToPlayer(actor);
            }
            case INVITE_PLAYER -> handleInvitePlayer(actor, payload.targetUuid());
            case KICK_MEMBER -> handleKickMember(actor, payload.targetUuid());
            case PROMOTE_LEADER -> handlePromoteLeader(actor, payload.targetUuid());
            case DISBAND -> handleDisbandHive(actor, payload.targetHiveId());
        }
    }

    public void handleUpdateHiveMeta(
        ServerPlayer actor,
        String hiveId,
        HivePrivacyMode privacyMode,
        boolean changePassword,
        String newPassword
    ) {
        if (hiveId == null || !hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null) {
            sendError(actor, "hivemind.gui.error.hive_not_found");
            return;
        }
        if (!canManageHive(actor, hive)) {
            sendError(actor, "hivemind.gui.error.not_leader");
            return;
        }
        HivePrivacyMode mode = privacyMode != null ? privacyMode : HivePrivacyMode.OPEN;
        String safePwd = newPassword != null ? newPassword : "";
        if (mode == HivePrivacyMode.PASSWORD && changePassword && safePwd.isBlank()) {
            sendError(actor, "hivemind.gui.error.password_required");
            return;
        }
        if (mode == HivePrivacyMode.PASSWORD && !changePassword && !hive.hasPassword()) {
            sendError(actor, "hivemind.gui.error.password_required");
            return;
        }

        hive.setPrivacyMode(mode);
        if (mode != HivePrivacyMode.PASSWORD) {
            hive.setPassword("");
        } else if (changePassword) {
            hive.setPassword(safePwd);
        }
        data.setDirty();
        sendInfo(actor, "hivemind.gui.info.meta_updated", displayName(hiveId));
        syncStateToAll();
    }

    public void handleUpdateSettings(ServerPlayer actor, String requestedHiveId, HiveSettings nextSettings) {
        handleUpdateSettings(actor, new HiveMindUpdateSettingsPayload(requestedHiveId, nextSettings));
    }

    public void handleUpdateSettings(ServerPlayer actor, HiveMindUpdateSettingsPayload payload) {
        if (payload == null) {
            return;
        }
        String requestedHiveId = payload.targetHiveId();
        String activeHiveId = this.ctx.resolvePlayerHiveId(actor);
        String targetHiveId = (requestedHiveId == null || requestedHiveId.isBlank()) ? activeHiveId : requestedHiveId;

        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            if (!HiveMindCommand.canUseCommands(actor)) {
                sendError(actor, "hivemind.gui.error.host_only_settings");
                syncStateToPlayer(actor);
                return;
            }
            HiveSettings next = payload.applyTo(HiveMindConfig.toHiveSettings()).sanitized();
            if (!HiveMindConfig.applyHiveSettings(next)) {
                sendSaveFailure(actor);
            }
            this.ctx.teamLifecycle().onConfigChanged(actor);
            return;
        }

        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(targetHiveId);
        if (hive == null) {
            sendError(actor, "hivemind.gui.error.hive_not_found");
            return;
        }
        if (!canEditHiveSettings(actor, hive)) {
            sendError(actor, "hivemind.gui.error.not_leader");
            syncStateToPlayer(actor);
            return;
        }

        HiveSettings next = payload.applyTo(hive.effectiveSettings()).sanitized();
        hive.setCustomSettings(true);
        hive.setSettings(next);
        data.setDirty();
        this.ctx.teamLifecycle().onHiveSettingsChanged(hive, actor);
        syncStateToAll();
    }

    public void handleUpdateVisitorToasts(ServerPlayer actor, boolean enabled) {
        if (!HiveMindCommand.canUseCommands(actor)) {
            sendError(actor, "hivemind.gui.error.host_only_settings");
            syncStateToPlayer(actor);
            return;
        }
        if (!HiveMindConfig.setVisitorTutorialToasts(enabled)) {
            sendSaveFailure(actor);
        }
        syncStateToAll();
    }

    private static void sendSaveFailure(ServerPlayer actor) {
        String reason = HiveMindConfig.getLastSaveErrorMessage();
        if (reason == null || reason.isBlank()) {
            reason = "I/O error";
        }
        sendError(actor, "hivemind.command.settings_save_failed", reason);
    }

    public void syncStateToPlayer(ServerPlayer player) {
        if (player != null && player.connection != null) {
            HiveMindNetworking.sendHiveState(player, buildStateSyncPayload(player));
        }
    }

    public void syncStateToAll() {
        for (ServerPlayer player : this.ctx.server().getPlayerList().getPlayers()) {
            syncStateToPlayer(player);
        }
    }

    public HiveMindStateSyncPayload buildStateSyncPayload(ServerPlayer player) {
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();

        String currentHiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (currentHiveId == null) {
            currentHiveId = this.ctx.resolvePlayerHiveId(player);
        }
        HiveMind currentHive = data.getIfPresent(currentHiveId);
        boolean isWorldDefault = HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId);
        UUID currentLeaderUuid = currentHive != null ? currentHive.getLeaderUuid() : null;
        String currentLeaderName = currentHive != null ? currentHive.getLeaderName() : "";
        HivePrivacyMode currentPrivacy = currentHive != null ? currentHive.getPrivacyMode() : HivePrivacyMode.OPEN;
        boolean currentHasPassword = currentHive != null && currentHive.hasPassword();
        boolean isAdmin = HiveMindCommand.canUseCommands(player);
        boolean isLeader = currentHive != null && currentHive.isLeader(player.getUUID());
        boolean canEditSettings = isLeader || isAdmin;
        boolean currentManaged = isWorldDefault || (currentHive != null && currentHive.isManaged());
        boolean departureDeletesHive = isLastTeamMember(player, currentHiveId, scoreboard);
        boolean visitorTutorialToasts = HiveMindConfig.isVisitorTutorialToastsEnabled();
        HiveSettings effectiveSettings = currentHive != null ? currentHive.effectiveSettings() : HiveMindConfig.toHiveSettings();

        List<HiveMindStateSyncPayload.MemberSummary> currentMembers = buildMemberList(currentHiveId, currentHive, currentLeaderUuid);
        List<HiveMindStateSyncPayload.HiveSummary> hives = buildHiveList(scoreboard, data, currentHiveId, isAdmin);
        List<HiveMindStateSyncPayload.InviteSummary> invites = buildInviteList(player.getUUID(), scoreboard, data);
        List<HiveMindStateSyncPayload.PlayerSummary> invitable = buildInvitableList(server, player, currentHiveId);

        return new HiveMindStateSyncPayload(
            currentHiveId,
            displayName(currentHiveId),
            isWorldDefault,
            currentLeaderUuid,
            currentLeaderName,
            currentPrivacy,
            currentHasPassword,
            isAdmin,
            isLeader,
            canEditSettings,
            currentManaged,
            departureDeletesHive,
            visitorTutorialToasts,
            effectiveSettings,
            currentMembers,
            hives,
            invites,
            invitable
        );
    }

    private List<HiveMindStateSyncPayload.MemberSummary> buildMemberList(
        String hiveId,
        @Nullable HiveMind hive,
        @Nullable UUID leaderUuid
    ) {
        Map<UUID, HiveMindStateSyncPayload.MemberSummary> map = new java.util.LinkedHashMap<>();
        List<ServerPlayer> online = this.ctx.getOnlineMembers(hiveId);
        for (ServerPlayer member : online) {
            UUID uuid = member.getUUID();
            map.put(uuid, new HiveMindStateSyncPayload.MemberSummary(
                uuid,
                member.getGameProfile().name(),
                true,
                uuid.equals(leaderUuid)
            ));
        }
        if (hive != null && !hive.isWorldDefaultHive()) {
            hive.getKnownMembers().forEach((uuid, name) -> map.putIfAbsent(
                uuid,
                new HiveMindStateSyncPayload.MemberSummary(uuid, name, false, uuid.equals(leaderUuid))
            ));
        }
        List<HiveMindStateSyncPayload.MemberSummary> list = new ArrayList<>(map.values());
        list.sort(Comparator
            .comparing(HiveMindStateSyncPayload.MemberSummary::leader).reversed()
            .thenComparing(HiveMindStateSyncPayload.MemberSummary::online).reversed()
            .thenComparing(HiveMindStateSyncPayload.MemberSummary::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(list);
    }

    private List<HiveMindStateSyncPayload.HiveSummary> buildHiveList(
        ServerScoreboard scoreboard,
        HiveMindData data,
        String currentHiveId,
        boolean viewerIsAdmin
    ) {
        List<HiveMindStateSyncPayload.HiveSummary> list = new ArrayList<>();
        // Always include general "world" (default) hive first.
        HiveMind worldHive = data.getIfPresent(HiveMindData.DEFAULT_HIVE_ID);
        int worldOnline = this.ctx.getOnlineMembers(HiveMindData.DEFAULT_HIVE_ID).size();
        list.add(new HiveMindStateSyncPayload.HiveSummary(
            HiveMindData.DEFAULT_HIVE_ID,
            WORLD_DISPLAY_NAME,
            HivePrivacyMode.OPEN,
            "",
            worldOnline,
            worldOnline,
            worldHive != null && worldHive.isCustomSettings(),
            HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId)
        ));

        for (PlayerTeam team : scoreboard.getPlayerTeams()) {
            String hiveId = HiveMindData.TEAM_HIVE_PREFIX + team.getName();
            boolean isCurrent = hiveId.equals(currentHiveId);
            if (!isCurrent && !HiveMindStateSyncPayload.fitsTextLimit(hiveId)) {
                // Vanilla /team names have no length limit; such teams cannot be addressed by the GUI payloads.
                continue;
            }
            HiveMind hive = data.getIfPresent(hiveId);
            if (hive != null && hive.isOrphaned()) {
                continue;
            }
            boolean managed = hive != null && hive.isManaged();
            if (!managed && !viewerIsAdmin && !isCurrent) {
                // Plain /team teams are admin-assigned; non-admins cannot join them through the GUI.
                continue;
            }
            int online = this.ctx.getOnlineMembers(hiveId).size();
            int known = hive != null ? hive.getKnownMembers().size() : 0;
            int total = Math.max(Math.max(online, known), team.getPlayers().size());
            list.add(new HiveMindStateSyncPayload.HiveSummary(
                hiveId,
                team.getName(),
                hive != null ? hive.getPrivacyMode() : HivePrivacyMode.OPEN,
                hive != null ? hive.getLeaderName() : "",
                online,
                total,
                hive != null && hive.isCustomSettings(),
                isCurrent
            ));
        }
        return List.copyOf(list);
    }

    private List<HiveMindStateSyncPayload.InviteSummary> buildInviteList(
        UUID playerUuid,
        ServerScoreboard scoreboard,
        HiveMindData data
    ) {
        Set<String> inviteHiveIds = this.ctx.pendingInvites().get(playerUuid);
        if (inviteHiveIds == null || inviteHiveIds.isEmpty()) {
            return List.of();
        }
        List<HiveMindStateSyncPayload.InviteSummary> invites = new ArrayList<>();
        inviteHiveIds.removeIf(hiveId -> {
            if (!hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
                return true;
            }
            String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
            return scoreboard.getPlayerTeam(teamName) == null;
        });
        for (String hiveId : inviteHiveIds) {
            HiveMind hive = data.getIfPresent(hiveId);
            invites.add(new HiveMindStateSyncPayload.InviteSummary(
                hiveId,
                displayName(hiveId),
                hive != null ? hive.getLeaderName() : ""
            ));
        }
        return List.copyOf(invites);
    }

    private List<HiveMindStateSyncPayload.PlayerSummary> buildInvitableList(
        MinecraftServer server,
        ServerPlayer requester,
        String currentHiveId
    ) {
        List<HiveMindStateSyncPayload.PlayerSummary> players = new ArrayList<>();
        for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
            if (candidate.getUUID().equals(requester.getUUID())) {
                continue;
            }
            String candidateHiveId = this.ctx.resolvePlayerHiveId(candidate);
            if (!currentHiveId.equals(candidateHiveId)) {
                players.add(new HiveMindStateSyncPayload.PlayerSummary(
                    candidate.getUUID(),
                    candidate.getGameProfile().name(),
                    displayName(candidateHiveId)
                ));
            }
        }
        players.sort(Comparator.comparing(HiveMindStateSyncPayload.PlayerSummary::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(players);
    }

    private void forceJoinFromInvite(ServerPlayer player, String targetHiveId) {
        if (targetHiveId == null || !targetHiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            sendError(player, "hivemind.gui.error.hive_not_found");
            return;
        }
        String teamName = targetHiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam targetTeam = scoreboard.getPlayerTeam(teamName);
        if (targetTeam == null) {
            sendError(player, "hivemind.gui.error.hive_not_found");
            syncStateToPlayer(player);
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind targetHive = data.getOrCreate(targetHiveId);
        if (!targetHive.isInitialized()) {
            targetHive.markInitializedEmpty();
        }
        String currentHiveId = this.ctx.resolvePlayerHiveId(player);

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
            scoreboard.addPlayerToTeam(player.getScoreboardName(), targetTeam);
            targetHive.recordKnownMember(player.getUUID(), player.getGameProfile().name());
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.joined", displayName(targetHiveId));
        syncStateToAll();
    }

    private void handleInvitePlayer(ServerPlayer actor, @Nullable UUID targetUuid) {
        String hiveId = this.ctx.resolvePlayerHiveId(actor);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null || !canManageHive(actor, hive)) {
            sendError(actor, "hivemind.gui.error.not_leader");
            return;
        }
        ServerPlayer target = targetUuid != null ? this.ctx.server().getPlayerList().getPlayer(targetUuid) : null;
        if (target == null) {
            sendError(actor, "hivemind.gui.error.player_offline");
            syncStateToPlayer(actor);
            return;
        }
        if (hiveId.equals(this.ctx.resolvePlayerHiveId(target))) {
            syncStateToPlayer(actor);
            return;
        }
        this.ctx.pendingInvites()
            .computeIfAbsent(target.getUUID(), ignored -> new LinkedHashSet<>())
            .add(hiveId);

        sendInfo(actor, "hivemind.gui.info.invite_sent", target.getGameProfile().name(), displayName(hiveId));
        sendInfo(target, "hivemind.gui.info.invite_received", actor.getGameProfile().name(), displayName(hiveId));
        syncStateToPlayer(actor);
        syncStateToPlayer(target);
    }

    private void handleKickMember(ServerPlayer actor, @Nullable UUID targetUuid) {
        String hiveId = this.ctx.resolvePlayerHiveId(actor);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || !canManageHive(actor, hive)) {
            sendError(actor, "hivemind.gui.error.not_leader");
            return;
        }
        if (targetUuid == null || targetUuid.equals(actor.getUUID())) {
            return;
        }

        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);
        ServerPlayer onlineTarget = server.getPlayerList().getPlayer(targetUuid);
        String targetName = onlineTarget != null
            ? onlineTarget.getGameProfile().name()
            : hive.getKnownMembers().get(targetUuid);

        // removePlayerFromTeam throws IllegalStateException unless the entry is on exactly this team
        // (stale offline name, left via /team leave, or a UUID from another hive sent by a modified client).
        boolean onTeam = team != null && targetName != null && scoreboard.getPlayersTeam(targetName) == team;
        if (!onTeam && !hive.getKnownMembers().containsKey(targetUuid)) {
            sendError(actor, "hivemind.gui.error.member_not_found");
            syncStateToPlayer(actor);
            return;
        }

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            if (onTeam) {
                scoreboard.removePlayerFromTeam(targetName, team);
            }
            hive.removeKnownMember(targetUuid);
            if (targetUuid.equals(hive.getLeaderUuid())) {
                hive.setLeader(actor.getUUID(), actor.getGameProfile().name());
            }
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        if (onlineTarget != null) {
            sendInfo(onlineTarget, "hivemind.gui.info.kicked", displayName(hiveId));
        }
        syncStateToAll();
    }

    private void handlePromoteLeader(ServerPlayer actor, @Nullable UUID targetUuid) {
        String hiveId = this.ctx.resolvePlayerHiveId(actor);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || !canManageHive(actor, hive)) {
            sendError(actor, "hivemind.gui.error.not_leader");
            return;
        }
        if (targetUuid == null) {
            return;
        }
        ServerPlayer onlineTarget = this.ctx.server().getPlayerList().getPlayer(targetUuid);
        String targetName = onlineTarget != null
            ? onlineTarget.getGameProfile().name()
            : hive.getKnownMembers().get(targetUuid);
        if (targetName == null || targetName.isBlank()) {
            sendError(actor, "hivemind.gui.error.member_not_found");
            return;
        }
        hive.setLeader(targetUuid, targetName);
        data.setDirty();
        sendInfo(actor, "hivemind.gui.info.leader_transferred", targetName);
        if (onlineTarget != null && onlineTarget != actor) {
            sendInfo(onlineTarget, "hivemind.gui.info.promoted_leader", displayName(hiveId));
        }
        syncStateToAll();
    }

    private void handleDisbandHive(ServerPlayer actor, String requestedHiveId) {
        String hiveId = (requestedHiveId == null || requestedHiveId.isBlank())
            ? this.ctx.resolvePlayerHiveId(actor)
            : requestedHiveId;
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId) || !hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null) {
            sendError(actor, "hivemind.gui.error.hive_not_found");
            return;
        }
        if (!canManageHive(actor, hive)) {
            sendError(actor, "hivemind.gui.error.not_leader");
            return;
        }

        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        PlayerTeam team = scoreboard.getPlayerTeam(teamName);

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            if (team != null) {
                for (String memberName : List.copyOf(team.getPlayers())) {
                    scoreboard.removePlayerFromTeam(memberName, team);
                }
                scoreboard.removePlayerTeam(team);
            }
            data.removeHive(hiveId);
            for (Set<String> invites : this.ctx.pendingInvites().values()) {
                invites.remove(hiveId);
            }
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(actor, "hivemind.gui.info.disbanded", teamName);
        syncStateToAll();
    }

    private void cleanupOrTransferBeforeDeparture(
        String oldHiveId,
        ServerPlayer leavingPlayer,
        ServerScoreboard scoreboard,
        HiveMindData data
    ) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(oldHiveId) || !oldHiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return;
        }
        HiveMind oldHive = data.getIfPresent(oldHiveId);
        if (oldHive == null) {
            return;
        }
        oldHive.removeKnownMember(leavingPlayer.getUUID());
        if (oldHive.isLeader(leavingPlayer.getUUID())) {
            UUID successorUuid = null;
            String successorName = "";
            for (ServerPlayer member : this.ctx.getOnlineMembers(oldHiveId)) {
                if (!member.getUUID().equals(leavingPlayer.getUUID())) {
                    successorUuid = member.getUUID();
                    successorName = member.getGameProfile().name();
                    break;
                }
            }
            if (successorUuid == null) {
                for (Map.Entry<UUID, String> entry : oldHive.getKnownMembers().entrySet()) {
                    if (!entry.getKey().equals(leavingPlayer.getUUID())) {
                        successorUuid = entry.getKey();
                        successorName = entry.getValue();
                        break;
                    }
                }
            }
            if (successorUuid != null) {
                oldHive.setLeader(successorUuid, successorName);
            } else {
                oldHive.clearLeader();
            }
        }
        String oldTeamName = oldHiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        PlayerTeam oldTeam = scoreboard.getPlayerTeam(oldTeamName);
        if (oldTeam != null) {
            scoreboard.removePlayerFromTeam(leavingPlayer.getScoreboardName(), oldTeam);
            if (oldTeam.getPlayers().isEmpty()) {
                scoreboard.removePlayerTeam(oldTeam);
                data.removeHive(oldHiveId);
            }
        }
    }

    /**
     * Non-admins may not move themselves out of an unmanaged (admin-assigned {@code /team}) team.
     */
    private boolean ensureCanDepart(ServerPlayer player, String currentHiveId) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId) || HiveMindCommand.canUseCommands(player)) {
            return true;
        }
        HiveMind current = this.ctx.data().getIfPresent(currentHiveId);
        if (current != null && current.isManaged()) {
            return true;
        }
        sendError(player, "hivemind.gui.error.unmanaged_team_locked", displayName(currentHiveId));
        syncStateToPlayer(player);
        return false;
    }

    /**
     * True when the player is the only scoreboard entry left on their team, i.e. leaving deletes the
     * hive's shared inventory, Ender Chest, equipment and progression.
     */
    private static boolean isLastTeamMember(ServerPlayer player, String hiveId, ServerScoreboard scoreboard) {
        if (hiveId == null || !hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return false;
        }
        PlayerTeam team = scoreboard.getPlayerTeam(hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length()));
        return team != null
            && team.getPlayers().size() <= 1
            && team.getPlayers().contains(player.getScoreboardName());
    }

    private boolean hasPendingInvite(UUID playerUuid, String hiveId) {
        Set<String> invites = this.ctx.pendingInvites().get(playerUuid);
        return invites != null && invites.contains(hiveId);
    }

    private void clearPendingInvite(UUID playerUuid, String hiveId) {
        Set<String> invites = this.ctx.pendingInvites().get(playerUuid);
        if (invites != null) {
            invites.remove(hiveId);
            if (invites.isEmpty()) {
                this.ctx.pendingInvites().remove(playerUuid);
            }
        }
    }

    private static void sendError(ServerPlayer player, String key, Object... args) {
        Component msg = HiveMindLang.translatable(key, args).withStyle(ChatFormatting.RED);
        player.sendSystemMessage(HiveMindLang.localizeForPlayer(msg, player));
    }

    private static void sendInfo(ServerPlayer player, String key, Object... args) {
        Component msg = HiveMindLang.translatable(key, args).withStyle(ChatFormatting.GREEN);
        player.sendSystemMessage(HiveMindLang.localizeForPlayer(msg, player));
    }

    /**
     * Per-player password attempt rate limiter with exponential backoff cooldowns.
     * Prevents brute-forcing and PBKDF2 CPU exhaustion from modified clients.
     */
    static final class PasswordRateLimiter {
        private static final class AttemptState {
            int consecutiveFailures;
            int lockoutLevel;
            long cooldownUntilMs;
            long lastNoticeMs;
        }

        private final LongSupplier clockMs;
        private final Map<UUID, AttemptState> attempts = new HashMap<>();

        PasswordRateLimiter(LongSupplier clockMs) {
            this.clockMs = clockMs;
        }

        long remainingCooldownMs(UUID playerUuid) {
            AttemptState state = this.attempts.get(playerUuid);
            if (state == null || state.cooldownUntilMs <= 0L) {
                return 0L;
            }
            long now = this.clockMs.getAsLong();
            return Math.max(0L, state.cooldownUntilMs - now);
        }

        boolean shouldNotifyRateLimit(UUID playerUuid) {
            AttemptState state = this.attempts.get(playerUuid);
            if (state == null) {
                return false;
            }
            long now = this.clockMs.getAsLong();
            if (now - state.lastNoticeMs >= RATE_LIMIT_NOTICE_INTERVAL_MS) {
                state.lastNoticeMs = now;
                return true;
            }
            return false;
        }

        long recordFailure(UUID playerUuid) {
            long now = this.clockMs.getAsLong();
            if (this.attempts.size() > 1024) {
                this.attempts.entrySet().removeIf(entry ->
                    entry.getValue().cooldownUntilMs <= now && now - entry.getValue().lastNoticeMs > MAX_PASSWORD_COOLDOWN_MS * 2
                );
            }
            AttemptState state = this.attempts.computeIfAbsent(playerUuid, ignored -> new AttemptState());
            state.consecutiveFailures++;
            if (state.consecutiveFailures < MAX_FAILED_PASSWORD_ATTEMPTS) {
                return 0L;
            }
            state.consecutiveFailures = 0;
            int shift = Math.min(state.lockoutLevel, 10);
            long cooldownMs = Math.min(MAX_PASSWORD_COOLDOWN_MS, BASE_PASSWORD_COOLDOWN_MS << shift);
            state.lockoutLevel++;
            state.cooldownUntilMs = now + cooldownMs;
            state.lastNoticeMs = now;
            return cooldownMs;
        }

        void recordSuccess(UUID playerUuid) {
            this.attempts.remove(playerUuid);
        }

        void clear() {
            this.attempts.clear();
        }
    }
}
