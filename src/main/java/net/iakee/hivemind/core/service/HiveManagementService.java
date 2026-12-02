package net.iakee.hivemind.core.service;

import net.iakee.hivemind.command.HiveMindCommand;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.core.HivePhoneticNames;
import net.iakee.hivemind.network.HiveMindHiveActionPayload;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.iakee.hivemind.network.HiveMindUpdateWorldHiveConfigPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.UnaryOperator;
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
    static final long INVITE_TTL_TICKS = 20L * 60L * 5L;
    static final long INVITE_RESEND_COOLDOWN_TICKS = 20L * 10L;
    static final long INVITE_RATE_WINDOW_TICKS = 20L * 10L;
    static final int MAX_INVITES_PER_WINDOW = 5;
    static final int MAX_PENDING_INVITES_PER_TARGET = 20;
    static final int MAX_PENDING_REQUESTS_PER_HIVE = MAX_PENDING_INVITES_PER_TARGET;

    static final Comparator<HiveMindStateSyncPayload.MemberSummary> MEMBER_COMPARATOR = Comparator
        .comparing(HiveMindStateSyncPayload.MemberSummary::leader, Comparator.reverseOrder())
        .thenComparing(HiveMindStateSyncPayload.MemberSummary::online, Comparator.reverseOrder())
        .thenComparing(HiveMindStateSyncPayload.MemberSummary::name, String.CASE_INSENSITIVE_ORDER);

    private final HiveMindContexts.TeamLifecycle ctx;
    private final PasswordRateLimiter passwordRateLimiter = new PasswordRateLimiter(System::currentTimeMillis);
    private final InviteRateLimiter inviteRateLimiter = new InviteRateLimiter();
    private final InviteRateLimiter joinRequestRateLimiter = new InviteRateLimiter();
    private boolean pendingStateSyncAll = false;
    private final Set<String> pendingStateSyncHives = new HashSet<>();
    private final Set<UUID> pendingStateSyncPlayers = new HashSet<>();
    private final Set<UUID> forceStateSyncPlayers = new HashSet<>();
    private final Map<UUID, HiveMindStateSyncPayload> lastSentStateSyncs = new HashMap<>();

    public HiveManagementService(HiveMindContexts.TeamLifecycle ctx) {
        this.ctx = ctx;
    }

    public void resetTransientState() {
        this.passwordRateLimiter.clear();
        this.inviteRateLimiter.clear();
        this.joinRequestRateLimiter.clear();
        this.pendingStateSyncAll = false;
        this.pendingStateSyncHives.clear();
        this.pendingStateSyncPlayers.clear();
        this.forceStateSyncPlayers.clear();
        this.lastSentStateSyncs.clear();
    }

    public void onPlayerDisconnected(UUID playerUuid) {
        this.pendingStateSyncPlayers.remove(playerUuid);
        this.forceStateSyncPlayers.remove(playerUuid);
        this.lastSentStateSyncs.remove(playerUuid);
        pruneJoinRequestsForPlayer(playerUuid);
    }

    /**
     * Called whenever a player's Hive membership changes (attach/detach reconciliation, solo wipe):
     * drops their outgoing join requests, which were consented to from the previous Hive (BL-022.02).
     */
    public void onPlayerHiveChanged(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        boolean hadRequests = false;
        for (Map<UUID, HiveMindContexts.JoinRequest> requests : this.ctx.pendingJoinRequests().values()) {
            if (requests.containsKey(playerUuid)) {
                hadRequests = true;
                break;
            }
        }
        if (hadRequests) {
            pruneJoinRequestsForPlayer(playerUuid);
            this.pendingStateSyncPlayers.add(playerUuid);
        }
    }

    public void onHiveRemoved(String hiveId) {
        pruneInvitesForHive(hiveId);
        pruneJoinRequestsForHive(hiveId);
    }

    public static String displayName(String hiveId) {
        return displayName(hiveId, null, null);
    }

    public static String displayName(String hiveId, @Nullable HiveMindData data, @Nullable MinecraftServer server) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return HiveMindConfig.formatGlobalHiveDisplayName(HiveMindConfig.resolveDefaultHiveBaseName(server));
        }
        if (hiveId == null || hiveId.isBlank()) {
            return "";
        }
        if (data != null) {
            HiveMind hive = data.getIfPresent(hiveId);
            if (hive != null && !hive.getDisplayName().isBlank()) {
                return hive.getDisplayName();
            }
        }
        if (hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        }
        return hiveId;
    }

    public String resolveDisplayName(String hiveId) {
        return displayName(hiveId, this.ctx.data(), this.ctx.server());
    }

    public static @Nullable String normalizeDisplayName(@Nullable String rawName) {
        if (rawName == null) {
            return null;
        }
        String collapsed = rawName.trim().replaceAll("\\s+", " ");
        if (collapsed.isEmpty()) {
            return null;
        }
        String teamName = normalizeTeamName(collapsed);
        return teamName != null ? collapsed : null;
    }

    public static @Nullable String normalizeTeamName(@Nullable String rawName) {
        if (rawName == null) {
            return null;
        }
        String collapsed = rawName.trim().replaceAll("\\s+", " ");
        String teamCandidate = collapsed.replace(' ', '_');
        if (!VALID_TEAM_NAME.matcher(teamCandidate).matches()) {
            return null;
        }
        String lowerTeam = teamCandidate.toLowerCase(Locale.ROOT);
        String lowerDisplay = collapsed.toLowerCase(Locale.ROOT);
        String configuredDefault = HiveMindConfig.getDefaultHiveName().toLowerCase(Locale.ROOT);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(lowerTeam)
            || WORLD_DISPLAY_NAME.equals(lowerTeam)
            || (!configuredDefault.isEmpty() && (configuredDefault.equals(lowerTeam) || configuredDefault.equals(lowerDisplay)))) {
            return null;
        }
        return teamCandidate;
    }

    private String generatePhoneticDisplayName(ServerScoreboard scoreboard, HiveMindData data, MinecraftServer server) {
        Set<String> taken = new HashSet<>();
        taken.add(HiveMindData.DEFAULT_HIVE_ID);
        taken.add(WORLD_DISPLAY_NAME);
        String globalBase = HiveMindConfig.resolveDefaultHiveBaseName(server).toLowerCase(Locale.ROOT);
        taken.add(globalBase);
        taken.add(globalBase.replace(' ', '_'));
        for (PlayerTeam team : scoreboard.getPlayerTeams()) {
            taken.add(team.getName().toLowerCase(Locale.ROOT));
            taken.add(team.getName().replace('_', ' ').toLowerCase(Locale.ROOT));
        }
        for (HiveMind hive : data.getAll()) {
            if (!hive.isOrphaned() && !hive.getDisplayName().isBlank()) {
                taken.add(hive.getDisplayName().toLowerCase(Locale.ROOT));
            }
        }
        return HivePhoneticNames.nextAvailableName(taken);
    }

    /**
     * Prevents the global Hive label from becoming indistinguishable from an existing team/Hive.
     * Spaces and underscores are equivalent because GUI-created team names replace spaces with underscores.
     */
    public boolean isDefaultHiveNameAvailable(@Nullable String rawName) {
        String cleanName = HiveMindConfig.sanitizeDefaultHiveName(rawName);
        if (cleanName.isEmpty()) {
            return true;
        }
        String candidate = collisionKey(cleanName);
        for (PlayerTeam team : this.ctx.server().getScoreboard().getPlayerTeams()) {
            if (candidate.equals(collisionKey(team.getName()))) {
                return false;
            }
        }
        for (HiveMind hive : this.ctx.data().getAll()) {
            if (!hive.isWorldDefaultHive()
                && !hive.isOrphaned()
                && !hive.getDisplayName().isBlank()
                && candidate.equals(collisionKey(hive.getDisplayName()))) {
                return false;
            }
        }
        return true;
    }

    private static String collisionKey(String name) {
        return name.trim()
            .replace('_', ' ')
            .replaceAll("\\s+", " ")
            .toLowerCase(Locale.ROOT);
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

    public boolean canAcceptJoinRequests(ServerPlayer actor, HiveMind hive) {
        if (HiveMindCommand.canUseCommands(actor)) {
            return true;
        }
        if (hive.isWorldDefaultHive()) {
            return false;
        }
        String actorHiveId = this.ctx.resolvePlayerHiveIdOrNull(actor);
        if (!hive.getId().equals(actorHiveId)) {
            return false;
        }
        return switch (hive.effectiveSettings().invitePermission()) {
            case ANY_MEMBER -> true;
            case LEADER_ONLY -> hive.isLeader(actor.getUUID());
            case ADMIN_ONLY -> false;
        };
    }

    public boolean canSendInvites(ServerPlayer actor, HiveMind hive) {
        return canAcceptJoinRequests(actor, hive);
    }

    public void handleCreateHive(
        ServerPlayer player,
        String rawName,
        HivePrivacyMode privacyMode,
        String password
    ) {
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();

        String displayLabel;
        String teamName;
        if (rawName == null || rawName.trim().isEmpty()) {
            displayLabel = generatePhoneticDisplayName(scoreboard, data, server);
            teamName = normalizeTeamName(displayLabel);
        } else {
            displayLabel = rawName.trim().replaceAll("\\s+", " ");
            teamName = normalizeTeamName(displayLabel);
        }
        String globalBase = HiveMindConfig.resolveDefaultHiveBaseName(server).toLowerCase(Locale.ROOT);
        if (teamName == null
            || teamName.toLowerCase(Locale.ROOT).equals(globalBase.replace(' ', '_'))
            || displayLabel.toLowerCase(Locale.ROOT).equals(globalBase)) {
            sendError(player, "hivemind.gui.error.invalid_name");
            return;
        }
        HivePrivacyMode mode = privacyMode != null ? privacyMode : HivePrivacyMode.OPEN;
        String safePassword = password != null ? password : "";
        if (mode == HivePrivacyMode.PASSWORD && safePassword.isBlank()) {
            sendError(player, "hivemind.gui.error.password_required");
            return;
        }

        if (scoreboard.getPlayerTeam(teamName) != null) {
            sendError(player, "hivemind.gui.error.name_taken", displayLabel);
            return;
        }

        String oldHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
        if (oldHiveId != null && !ensureCanDepart(player, oldHiveId)) {
            return;
        }
        String newHiveId = HiveMindData.TEAM_HIVE_PREFIX + teamName;

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            if (oldHiveId != null) {
                cleanupOrTransferBeforeDeparture(oldHiveId, player, scoreboard, data);
            }
            data.removeSoloPlayer(player.getUUID());
            pruneJoinRequestsForPlayer(player.getUUID());

            HiveMind stale = data.getIfPresent(newHiveId);
            if (stale != null && stale.isOrphaned()) {
                data.removeHive(newHiveId);
            }

            HiveMind newHive = data.getOrCreate(newHiveId);
            newHive.markInitializedEmpty();
            newHive.setManaged(true);
            newHive.setDisplayName(displayLabel);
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

        sendInfo(player, "hivemind.gui.info.created", displayLabel);
        syncStateToAll();
    }

    public void handleJoinHive(ServerPlayer player, String targetHiveId, String password) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            handleJoinDefaultHive(player);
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

        String currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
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
        if (currentHiveId != null && !ensureCanDepart(player, currentHiveId)) {
            return;
        }
        boolean isLeader = targetHive.isLeader(player.getUUID());
        boolean hasInvite = getValidPendingInvite(player.getUUID(), targetHiveId, currentGameTime()) != null;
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
            if (currentHiveId != null) {
                cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
            }
            data.removeSoloPlayer(player.getUUID());
            scoreboard.addPlayerToTeam(player.getScoreboardName(), targetTeam);
            targetHive.recordKnownMember(player.getUUID(), player.getGameProfile().name());
            clearPendingInvite(player.getUUID(), targetHiveId);
            clearJoinRequest(targetHiveId, player.getUUID());
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.joined", displayName(targetHiveId));
        syncStateToAll();
    }

    private void handleJoinDefaultHive(ServerPlayer player) {
        String currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
        if (HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId)) {
            syncStateToPlayer(player);
            return;
        }
        if (currentHiveId != null && !ensureCanDepart(player, currentHiveId)) {
            return;
        }
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            if (currentHiveId != null) {
                cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
            }
            data.removeSoloPlayer(player.getUUID());
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.joined", displayName(HiveMindData.DEFAULT_HIVE_ID));
        syncStateToAll();
    }

    public void handleLeaveHive(ServerPlayer player) {
        String currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
        if (currentHiveId == null) {
            syncStateToPlayer(player);
            return;
        }
        if (!ensureCanDepart(player, currentHiveId)) {
            return;
        }

        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();
        boolean leaveToSolo = HiveMindConfig.isAllowNoHiveEnabled();

        if (!leaveToSolo && HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId)) {
            sendError(player, "hivemind.gui.error.no_hive_disabled");
            syncStateToPlayer(player);
            return;
        }

        String leftDisplay = displayName(currentHiveId);
        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            if (!HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId)) {
                cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
                PlayerTeam currentTeam = player.getTeam();
                if (currentTeam != null) {
                    scoreboard.removePlayerFromTeam(player.getScoreboardName(), currentTeam);
                    if (currentTeam.getPlayers().isEmpty()) {
                        scoreboard.removePlayerTeam(currentTeam);
                        data.removeHive(currentHiveId);
                    }
                }
            }
            if (leaveToSolo) {
                this.ctx.teamLifecycle().wipeAndRespawnPlayerSolo(player);
            }
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        if (leaveToSolo) {
            sendInfo(player, "hivemind.gui.info.left_to_solo", leftDisplay);
        } else {
            sendInfo(player, "hivemind.gui.info.left_to_world", leftDisplay, displayName(HiveMindData.DEFAULT_HIVE_ID));
        }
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
                if (getValidPendingInvite(actor.getUUID(), payload.targetHiveId(), currentGameTime()) != null) {
                    String currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(actor);
                    if (currentHiveId != null && !ensureCanDepart(actor, currentHiveId)) {
                        return;
                    }
                    clearPendingInvite(actor.getUUID(), payload.targetHiveId());
                    forceJoinFromInvite(actor, payload.targetHiveId());
                } else {
                    clearPendingInvite(actor.getUUID(), payload.targetHiveId());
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
            case REQUEST_JOIN -> handleRequestJoin(actor, payload.targetHiveId());
            case APPROVE_JOIN_REQUEST -> handleApproveJoinRequest(actor, payload.targetUuid());
            case DENY_JOIN_REQUEST -> handleDenyJoinRequest(actor, payload.targetUuid());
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
        String activeHiveId = this.ctx.resolvePlayerHiveIdOrNull(actor);
        String targetHiveId = (requestedHiveId == null || requestedHiveId.isBlank())
            ? (activeHiveId != null ? activeHiveId : HiveMindData.DEFAULT_HIVE_ID)
            : requestedHiveId;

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
        applyCustomHiveSettings(hive, next, actor);
    }

    public @Nullable String resolveCommandTargetHiveId(@Nullable String rawHiveId) {
        if (rawHiveId == null) {
            return null;
        }
        String trimmed = rawHiveId.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (HiveMindData.DEFAULT_HIVE_ID.equals(trimmed)) {
            return HiveMindData.DEFAULT_HIVE_ID;
        }
        MinecraftServer server = this.ctx.server();
        HiveMindData data = this.ctx.data();
        ServerScoreboard scoreboard = server.getScoreboard();

        HiveMind exact = data.getIfPresent(trimmed);
        if (exact != null && !exact.isOrphaned()) {
            return trimmed;
        }
        if (!trimmed.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            String teamHiveId = HiveMindData.TEAM_HIVE_PREFIX + trimmed;
            HiveMind teamHive = data.getIfPresent(teamHiveId);
            if ((teamHive != null && !teamHive.isOrphaned()) || scoreboard.getPlayerTeam(trimmed) != null) {
                return teamHiveId;
            }
            if (WORLD_DISPLAY_NAME.equalsIgnoreCase(trimmed)
                || HiveMindConfig.resolveDefaultHiveBaseName(server).equalsIgnoreCase(trimmed)
                || resolveDisplayName(HiveMindData.DEFAULT_HIVE_ID).equalsIgnoreCase(trimmed)) {
                return HiveMindData.DEFAULT_HIVE_ID;
            }
            return null;
        }
        String teamName = trimmed.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        return scoreboard.getPlayerTeam(teamName) != null ? trimmed : null;
    }

    public List<String> getCommandHiveSuggestions() {
        Set<String> suggestions = new LinkedHashSet<>();
        suggestions.add(HiveMindData.DEFAULT_HIVE_ID);
        HiveMindData data = this.ctx.data();
        for (HiveMind hive : data.getAll()) {
            if (hive.isOrphaned() || hive.isWorldDefaultHive()) {
                continue;
            }
            String id = hive.getId();
            suggestions.add(id.startsWith(HiveMindData.TEAM_HIVE_PREFIX)
                ? id.substring(HiveMindData.TEAM_HIVE_PREFIX.length())
                : id);
        }
        for (PlayerTeam team : this.ctx.server().getScoreboard().getPlayerTeams()) {
            suggestions.add(team.getName());
        }
        return List.copyOf(suggestions);
    }

    public HiveSettings getEffectiveSettingsForHive(String hiveId) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return HiveMindConfig.toHiveSettings();
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        return hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
    }

    public boolean isHiveCustomSettings(String hiveId) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return false;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        return hive != null && hive.isCustomSettings();
    }

    public @Nullable HiveSettings updateHiveSettingsFromCommand(
        String hiveId,
        @Nullable ServerPlayer initiator,
        UnaryOperator<HiveSettings> updater
    ) {
        HiveMind hive = resolveOrCreateCommandTeamHive(hiveId);
        if (hive == null) {
            return null;
        }
        HiveSettings next = updater.apply(hive.effectiveSettings()).sanitized();
        applyCustomHiveSettings(hive, next, initiator);
        return next;
    }

    public boolean clearHiveCustomSettingsFromCommand(String hiveId, @Nullable ServerPlayer initiator) {
        if (HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return false;
        }
        HiveMind existing = this.ctx.data().getIfPresent(hiveId);
        if (existing == null) {
            if (!hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
                return false;
            }
            String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
            return this.ctx.server().getScoreboard().getPlayerTeam(teamName) != null;
        }
        if (existing.isOrphaned()) {
            return false;
        }
        if (existing.isCustomSettings()) {
            existing.setCustomSettings(false);
            existing.setSettings(HiveSettings.defaults());
            this.ctx.data().setDirty();
            this.ctx.teamLifecycle().onHiveSettingsChanged(existing, initiator);
            syncStateToAll();
        }
        return true;
    }

    private @Nullable HiveMind resolveOrCreateCommandTeamHive(String hiveId) {
        if (hiveId == null || HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return null;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive != null) {
            return hive.isOrphaned() ? null : hive;
        }
        if (!hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return null;
        }
        String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        if (this.ctx.server().getScoreboard().getPlayerTeam(teamName) == null) {
            return null;
        }
        HiveMind created = data.getOrCreate(hiveId);
        if (!created.isInitialized()) {
            created.markInitializedEmpty();
        }
        return created;
    }

    private void applyCustomHiveSettings(HiveMind hive, HiveSettings next, @Nullable ServerPlayer initiator) {
        boolean wasCustomSettings = hive.isCustomSettings();
        hive.setCustomSettings(true);
        hive.setSettings(next);
        this.ctx.data().setDirty();
        pruneInvalidInvitesForHive(hive.getId(), hive, currentGameTime());
        this.ctx.teamLifecycle().onHiveSettingsChanged(hive, initiator);
        if (wasCustomSettings) {
            syncStateToHive(hive.getId());
        } else {
            syncStateToAll();
        }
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

    public void handleUpdateWorldHiveConfig(
        ServerPlayer actor,
        HiveMindUpdateWorldHiveConfigPayload payload
    ) {
        if (payload == null) {
            return;
        }
        if (!HiveMindCommand.canUseCommands(actor)) {
            sendError(actor, "hivemind.gui.error.host_only_settings");
            syncStateToPlayer(actor);
            return;
        }
        String nextDefaultHiveName = payload.changes(HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_NAME)
            ? payload.defaultHiveName()
            : HiveMindConfig.getDefaultHiveName();
        if (payload.changes(HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_NAME)
            && !isDefaultHiveNameAvailable(nextDefaultHiveName)) {
            sendError(actor, "hivemind.gui.error.name_taken", payload.defaultHiveName());
            syncStateToPlayer(actor);
            return;
        }
        if (!HiveMindConfig.applyWorldHiveConfig(
            payload.changes(HiveMindUpdateWorldHiveConfigPayload.VISITOR_TUTORIAL_TOASTS)
                ? payload.visitorTutorialToasts()
                : HiveMindConfig.isVisitorTutorialToastsEnabled(),
            nextDefaultHiveName,
            payload.changes(HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_JOIN_MODE)
                ? payload.defaultHiveJoinMode()
                : HiveMindConfig.getDefaultHiveJoinMode(),
            payload.changes(HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_MEMBERS)
                ? payload.defaultHiveMembers()
                : HiveMindConfig.getDefaultHiveMembers(),
            payload.changes(HiveMindUpdateWorldHiveConfigPayload.ALLOW_NO_HIVE)
                ? payload.allowNoHive()
                : HiveMindConfig.isAllowNoHiveEnabled(),
            payload.changes(HiveMindUpdateWorldHiveConfigPayload.SHOW_KOFI_BUTTON)
                ? payload.showKofiButton()
                : HiveMindConfig.isShowKofiButtonEnabled()
        )) {
            sendSaveFailure(actor);
        }
        this.ctx.teamLifecycle().onConfigChanged(actor);
    }

    private static void sendSaveFailure(ServerPlayer actor) {
        String reason = HiveMindConfig.getLastSaveErrorMessage();
        if (reason == null || reason.isBlank()) {
            reason = "I/O error";
        }
        sendError(actor, "hivemind.command.settings_save_failed", reason);
    }

    public void syncStateOnJoin(ServerPlayer player) {
        if (player == null || player.connection == null) {
            return;
        }
        MinecraftServer server = this.ctx.server();
        SyncSnapshot snapshot = SyncSnapshot.capture(this.ctx, server);
        HiveMindStateSyncPayload payload = buildStateSyncPayload(player, snapshot, currentGameTime());
        this.lastSentStateSyncs.put(player.getUUID(), payload);
        HiveMindNetworking.sendHiveState(player, payload);
        // Notify other online players once at the end of the tick; lastSentStateSyncs suppresses duplicate sends to player.
        syncStateToAll();
    }

    public void syncStateToPlayer(ServerPlayer player) {
        if (player != null && player.connection != null) {
            UUID uuid = player.getUUID();
            this.pendingStateSyncPlayers.add(uuid);
            this.forceStateSyncPlayers.add(uuid);
        }
    }

    public void syncStateToHive(String hiveId) {
        if (hiveId != null && !hiveId.isBlank()) {
            this.pendingStateSyncHives.add(hiveId);
        }
    }

    public void syncStateToAll() {
        this.pendingStateSyncAll = true;
    }

    public void onEndServerTick(long gameTime) {
        if (!this.ctx.pendingInvites().isEmpty()) {
            pruneExpiredAndInvalidInvites(gameTime);
        }
        if (!this.ctx.pendingJoinRequests().isEmpty()) {
            pruneExpiredAndInvalidJoinRequests(gameTime);
        }
        flushPendingStateSyncs(gameTime);
    }

    private void flushPendingStateSyncs(long gameTime) {
        if (!this.pendingStateSyncAll
            && this.pendingStateSyncHives.isEmpty()
            && this.pendingStateSyncPlayers.isEmpty()) {
            return;
        }

        boolean syncAll = this.pendingStateSyncAll;
        Set<String> targetHives = syncAll || this.pendingStateSyncHives.isEmpty()
            ? Set.of()
            : Set.copyOf(this.pendingStateSyncHives);
        Set<UUID> targetPlayers = syncAll || this.pendingStateSyncPlayers.isEmpty()
            ? Set.of()
            : Set.copyOf(this.pendingStateSyncPlayers);
        Set<UUID> forcePlayers = this.forceStateSyncPlayers.isEmpty()
            ? Set.of()
            : Set.copyOf(this.forceStateSyncPlayers);

        this.pendingStateSyncAll = false;
        this.pendingStateSyncHives.clear();
        this.pendingStateSyncPlayers.clear();
        this.forceStateSyncPlayers.clear();

        MinecraftServer server = this.ctx.server();
        List<ServerPlayer> recipients;
        if (syncAll) {
            recipients = server.getPlayerList().getPlayers();
        } else {
            Map<UUID, ServerPlayer> uniqueRecipients = new LinkedHashMap<>();
            for (String hiveId : targetHives) {
                for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
                    uniqueRecipients.put(member.getUUID(), member);
                }
            }
            for (UUID playerUuid : targetPlayers) {
                ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
                if (player != null) {
                    uniqueRecipients.put(player.getUUID(), player);
                }
            }
            recipients = List.copyOf(uniqueRecipients.values());
        }

        if (recipients.isEmpty()) {
            return;
        }

        SyncSnapshot snapshot = SyncSnapshot.capture(this.ctx, server);
        for (ServerPlayer recipient : recipients) {
            if (recipient == null || recipient.connection == null) {
                continue;
            }
            UUID uuid = recipient.getUUID();
            HiveMindStateSyncPayload payload = buildStateSyncPayload(recipient, snapshot, gameTime);
            boolean force = forcePlayers.contains(uuid);
            if (force || !payload.equals(this.lastSentStateSyncs.get(uuid))) {
                this.lastSentStateSyncs.put(uuid, payload);
                HiveMindNetworking.sendHiveState(recipient, payload);
            }
        }
    }

    public HiveMindStateSyncPayload buildStateSyncPayload(ServerPlayer player) {
        MinecraftServer server = this.ctx.server();
        return buildStateSyncPayload(player, SyncSnapshot.capture(this.ctx, server), currentGameTime());
    }

    private HiveMindStateSyncPayload buildStateSyncPayload(
        ServerPlayer player,
        SyncSnapshot snapshot,
        long gameTime
    ) {
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();

        String currentHiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (currentHiveId == null) {
            currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);
        }
        boolean inHive = currentHiveId != null;
        String safeHiveId = inHive ? currentHiveId : HiveMindData.NO_HIVE_ID;
        HiveMind currentHive = inHive ? data.getIfPresent(safeHiveId) : null;
        boolean isWorldDefault = inHive && HiveMindData.DEFAULT_HIVE_ID.equals(safeHiveId);
        UUID currentLeaderUuid = currentHive != null ? currentHive.getLeaderUuid() : null;
        String currentLeaderName = currentHive != null ? currentHive.getLeaderName() : "";
        HivePrivacyMode currentPrivacy = currentHive != null ? currentHive.getPrivacyMode() : HivePrivacyMode.OPEN;
        boolean currentHasPassword = currentHive != null && currentHive.hasPassword();
        boolean isAdmin = HiveMindCommand.canUseCommands(player);
        boolean isLeader = currentHive != null && currentHive.isLeader(player.getUUID());
        boolean canEditSettings = isAdmin || (inHive && !isWorldDefault && isLeader);
        boolean canManageRequests = inHive && !isWorldDefault && currentHive != null && canAcceptJoinRequests(player, currentHive);
        boolean currentManaged = !inHive || isWorldDefault || (currentHive != null && currentHive.isManaged());
        boolean departureDeletesHive = inHive && isLastTeamMember(player, safeHiveId, scoreboard);
        boolean visitorTutorialToasts = HiveMindConfig.isVisitorTutorialToastsEnabled();
        boolean allowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        boolean showKofiButton = HiveMindConfig.isShowKofiButtonEnabled();
        HiveSettings effectiveSettings = currentHive != null ? currentHive.effectiveSettings() : HiveMindConfig.toHiveSettings();

        List<HiveMindStateSyncPayload.MemberSummary> currentMembers = inHive
            ? buildMemberList(this.ctx, safeHiveId, currentHive, currentLeaderUuid)
            : List.of();
        List<HiveMindStateSyncPayload.HiveSummary> hives = buildHiveList(snapshot, safeHiveId, isAdmin);
        List<HiveMindStateSyncPayload.InviteSummary> invites = buildInviteList(player.getUUID(), server, scoreboard, data, gameTime);
        List<HiveMindStateSyncPayload.PlayerSummary> invitable = canManageRequests
            ? buildInvitableList(snapshot, player.getUUID(), safeHiveId)
            : List.of();
        List<HiveMindStateSyncPayload.JoinRequestSummary> pendingRequests = canManageRequests
            ? buildJoinRequestList(safeHiveId, snapshot, server, scoreboard, data, gameTime)
            : List.of();
        List<String> outgoingRequests = buildOutgoingJoinRequestList(player.getUUID(), server, scoreboard, data, gameTime);

        return new HiveMindStateSyncPayload(
            safeHiveId,
            inHive ? resolveDisplayName(safeHiveId) : "",
            inHive,
            isWorldDefault,
            currentLeaderUuid,
            currentLeaderName,
            currentPrivacy,
            currentHasPassword,
            isAdmin,
            isLeader,
            canEditSettings,
            canManageRequests,
            currentManaged,
            departureDeletesHive,
            visitorTutorialToasts,
            allowNoHive,
            showKofiButton,
            HiveMindConfig.getDefaultHiveName(),
            HiveMindConfig.getDefaultHiveJoinMode(),
            HiveMindConfig.getDefaultHiveMembers(),
            effectiveSettings,
            currentMembers,
            hives,
            invites,
            invitable,
            pendingRequests,
            outgoingRequests
        );
    }

    static List<HiveMindStateSyncPayload.MemberSummary> sortMembers(List<HiveMindStateSyncPayload.MemberSummary> members) {
        List<HiveMindStateSyncPayload.MemberSummary> list = new ArrayList<>(members);
        list.sort(MEMBER_COMPARATOR);
        return List.copyOf(list);
    }

    private static List<HiveMindStateSyncPayload.MemberSummary> buildMemberList(
        HiveMindContexts.TeamLifecycle ctx,
        String hiveId,
        @Nullable HiveMind hive,
        @Nullable UUID leaderUuid
    ) {
        Map<UUID, HiveMindStateSyncPayload.MemberSummary> map = new LinkedHashMap<>();
        List<ServerPlayer> online = ctx.getOnlineMembers(hiveId);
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
        return sortMembers(List.copyOf(map.values()));
    }

    private List<HiveMindStateSyncPayload.HiveSummary> buildHiveList(
        SyncSnapshot snapshot,
        String currentHiveId,
        boolean viewerIsAdmin
    ) {
        List<HiveMindStateSyncPayload.HiveSummary> list = new ArrayList<>(1 + snapshot.teamEntries().size());
        list.add(new HiveMindStateSyncPayload.HiveSummary(
            HiveMindData.DEFAULT_HIVE_ID,
            resolveDisplayName(HiveMindData.DEFAULT_HIVE_ID),
            HivePrivacyMode.OPEN,
            "",
            snapshot.worldOnlineCount(),
            snapshot.worldOnlineCount(),
            snapshot.worldCustomSettings(),
            HiveMindData.DEFAULT_HIVE_ID.equals(currentHiveId),
            true,
            snapshot.worldMembers()
        ));

        for (SyncSnapshot.TeamEntry entry : snapshot.teamEntries()) {
            boolean isCurrent = entry.hiveId().equals(currentHiveId);
            if (!isCurrent && !entry.fitsTextLimit()) {
                continue;
            }
            if (!entry.managed() && !viewerIsAdmin && !isCurrent) {
                continue;
            }
            list.add(new HiveMindStateSyncPayload.HiveSummary(
                entry.hiveId(),
                entry.displayName(),
                entry.privacyMode(),
                entry.leaderName(),
                entry.onlineCount(),
                entry.totalCount(),
                entry.customSettings(),
                isCurrent,
                entry.managed(),
                entry.members()
            ));
        }
        return List.copyOf(list);
    }

    private List<HiveMindStateSyncPayload.InviteSummary> buildInviteList(
        UUID playerUuid,
        MinecraftServer server,
        ServerScoreboard scoreboard,
        HiveMindData data,
        long gameTime
    ) {
        Map<String, HiveMindContexts.PendingInvite> inviteMap = this.ctx.pendingInvites().get(playerUuid);
        if (inviteMap == null || inviteMap.isEmpty()) {
            return List.of();
        }
        // Strictly read-only: invalid/expired entries are pruned during server tick or hive mutations.
        List<HiveMindStateSyncPayload.InviteSummary> invites = new ArrayList<>();
        for (HiveMindContexts.PendingInvite invite : inviteMap.values()) {
            if (!isInviteValid(server, scoreboard, data, invite, gameTime)) {
                continue;
            }
            HiveMind hive = data.getIfPresent(invite.hiveId());
            invites.add(new HiveMindStateSyncPayload.InviteSummary(
                invite.hiveId(),
                displayName(invite.hiveId(), data, server),
                hive != null ? hive.getLeaderName() : ""
            ));
        }
        return List.copyOf(invites);
    }

    private List<HiveMindStateSyncPayload.PlayerSummary> buildInvitableList(
        SyncSnapshot snapshot,
        UUID requesterUuid,
        String currentHiveId
    ) {
        List<HiveMindStateSyncPayload.PlayerSummary> players = new ArrayList<>();
        for (SyncSnapshot.OnlinePlayerEntry candidate : snapshot.onlinePlayers()) {
            if (candidate.uuid().equals(requesterUuid)) {
                continue;
            }
            if (!currentHiveId.equals(candidate.hiveId())) {
                players.add(new HiveMindStateSyncPayload.PlayerSummary(
                    candidate.uuid(),
                    candidate.name(),
                    candidate.hiveDisplayName()
                ));
            }
        }
        return List.copyOf(players);
    }

    private List<HiveMindStateSyncPayload.JoinRequestSummary> buildJoinRequestList(
        String hiveId,
        SyncSnapshot snapshot,
        MinecraftServer server,
        ServerScoreboard scoreboard,
        HiveMindData data,
        long gameTime
    ) {
        Map<UUID, HiveMindContexts.JoinRequest> requests = this.ctx.pendingJoinRequests().get(hiveId);
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> onlineHiveNames = new HashMap<>();
        for (SyncSnapshot.OnlinePlayerEntry entry : snapshot.onlinePlayers()) {
            onlineHiveNames.put(entry.uuid(), entry.hiveDisplayName());
        }
        List<HiveMindStateSyncPayload.JoinRequestSummary> list = new ArrayList<>();
        for (HiveMindContexts.JoinRequest req : requests.values()) {
            if (!isJoinRequestValid(server, scoreboard, data, req, gameTime)) {
                continue;
            }
            list.add(new HiveMindStateSyncPayload.JoinRequestSummary(
                req.requesterUuid(),
                req.requesterName(),
                onlineHiveNames.getOrDefault(req.requesterUuid(), "")
            ));
        }
        list.sort(Comparator.comparing(HiveMindStateSyncPayload.JoinRequestSummary::requesterName, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(list);
    }

    private List<String> buildOutgoingJoinRequestList(
        UUID playerUuid,
        MinecraftServer server,
        ServerScoreboard scoreboard,
        HiveMindData data,
        long gameTime
    ) {
        if (this.ctx.pendingJoinRequests().isEmpty()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (Map.Entry<String, Map<UUID, HiveMindContexts.JoinRequest>> entry : this.ctx.pendingJoinRequests().entrySet()) {
            HiveMindContexts.JoinRequest req = entry.getValue().get(playerUuid);
            if (req != null && isJoinRequestValid(server, scoreboard, data, req, gameTime)) {
                list.add(entry.getKey());
            }
        }
        return List.copyOf(list);
    }

    private record SyncSnapshot(
        int worldOnlineCount,
        boolean worldCustomSettings,
        List<HiveMindStateSyncPayload.MemberSummary> worldMembers,
        List<TeamEntry> teamEntries,
        List<OnlinePlayerEntry> onlinePlayers
    ) {
        private record TeamEntry(
            String hiveId,
            String teamName,
            String displayName,
            HivePrivacyMode privacyMode,
            String leaderName,
            int onlineCount,
            int totalCount,
            boolean customSettings,
            boolean managed,
            boolean fitsTextLimit,
            List<HiveMindStateSyncPayload.MemberSummary> members
        ) {
        }

        private record OnlinePlayerEntry(UUID uuid, String name, String hiveId, String hiveDisplayName) {
        }

        static SyncSnapshot capture(HiveMindContexts.TeamLifecycle ctx, MinecraftServer server) {
            ServerScoreboard scoreboard = server.getScoreboard();
            HiveMindData data = ctx.data();

            HiveMind worldHive = data.getIfPresent(HiveMindData.DEFAULT_HIVE_ID);
            int worldOnline = ctx.getOnlineMembers(HiveMindData.DEFAULT_HIVE_ID).size();
            boolean worldCustom = worldHive != null && worldHive.isCustomSettings();
            List<HiveMindStateSyncPayload.MemberSummary> worldMembers = buildMemberList(
                ctx, HiveMindData.DEFAULT_HIVE_ID, worldHive, null
            );

            List<TeamEntry> teams = new ArrayList<>();
            for (PlayerTeam team : scoreboard.getPlayerTeams()) {
                String hiveId = HiveMindData.TEAM_HIVE_PREFIX + team.getName();
                HiveMind hive = data.getIfPresent(hiveId);
                if (hive != null && hive.isOrphaned()) {
                    continue;
                }
                int online = ctx.getOnlineMembers(hiveId).size();
                int known = hive != null ? hive.getKnownMembers().size() : 0;
                int total = Math.max(Math.max(online, known), team.getPlayers().size());
                UUID leaderUuid = hive != null ? hive.getLeaderUuid() : null;
                teams.add(new TeamEntry(
                    hiveId,
                    team.getName(),
                    displayName(hiveId, data, server),
                    hive != null ? hive.getPrivacyMode() : HivePrivacyMode.OPEN,
                    hive != null ? hive.getLeaderName() : "",
                    online,
                    total,
                    hive != null && hive.isCustomSettings(),
                    hive != null && hive.isManaged(),
                    HiveMindStateSyncPayload.fitsTextLimit(hiveId),
                    buildMemberList(ctx, hiveId, hive, leaderUuid)
                ));
            }

            List<ServerPlayer> serverPlayers = server.getPlayerList().getPlayers();
            List<OnlinePlayerEntry> players = new ArrayList<>(serverPlayers.size());
            for (ServerPlayer candidate : serverPlayers) {
                String candidateHiveId = ctx.getAttachedHiveId(candidate.getUUID());
                if (candidateHiveId == null) {
                    candidateHiveId = ctx.resolvePlayerHiveIdOrNull(candidate);
                }
                String safeCandidateHiveId = candidateHiveId != null ? candidateHiveId : HiveMindData.NO_HIVE_ID;
                players.add(new OnlinePlayerEntry(
                    candidate.getUUID(),
                    candidate.getGameProfile().name(),
                    safeCandidateHiveId,
                    displayName(safeCandidateHiveId, data, server)
                ));
            }
            players.sort(Comparator.comparing(OnlinePlayerEntry::name, String.CASE_INSENSITIVE_ORDER));
            return new SyncSnapshot(worldOnline, worldCustom, worldMembers, List.copyOf(teams), List.copyOf(players));
        }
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
        String currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(player);

        this.ctx.teamLifecycle().beginTeamMutation();
        try {
            if (currentHiveId != null) {
                cleanupOrTransferBeforeDeparture(currentHiveId, player, scoreboard, data);
            }
            data.removeSoloPlayer(player.getUUID());
            scoreboard.addPlayerToTeam(player.getScoreboardName(), targetTeam);
            targetHive.recordKnownMember(player.getUUID(), player.getGameProfile().name());
            clearJoinRequest(targetHiveId, player.getUUID());
            data.setDirty();
        } finally {
            this.ctx.teamLifecycle().endTeamMutation();
        }

        sendInfo(player, "hivemind.gui.info.joined", displayName(targetHiveId));
        syncStateToAll();
    }

    private void handleInvitePlayer(ServerPlayer actor, @Nullable UUID targetUuid) {
        String hiveId = this.ctx.resolvePlayerHiveId(actor);
        if (hiveId.isEmpty() || HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || !canSendInvites(actor, hive)) {
            sendError(actor, "hivemind.gui.error.invite_not_allowed");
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

        long nowTick = currentGameTime();
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        Map<String, HiveMindContexts.PendingInvite> targetInvites = this.ctx.pendingInvites().get(target.getUUID());
        if (targetInvites != null) {
            HiveMindContexts.PendingInvite existing = targetInvites.get(hiveId);
            if (existing != null) {
                if (isInviteValid(server, scoreboard, data, existing, nowTick)) {
                    sendError(actor, "hivemind.gui.error.invite_already_pending", target.getGameProfile().name(), displayName(hiveId));
                    syncStateToPlayer(actor);
                    return;
                }
                clearPendingInvite(target.getUUID(), hiveId);
                targetInvites = this.ctx.pendingInvites().get(target.getUUID());
            }
            if (targetInvites != null && targetInvites.size() >= MAX_PENDING_INVITES_PER_TARGET) {
                sendError(actor, "hivemind.gui.error.invite_rate_limited");
                return;
            }
        }
        if (!this.inviteRateLimiter.canSendInvite(actor.getUUID(), hiveId, target.getUUID(), nowTick)) {
            sendError(actor, "hivemind.gui.error.invite_rate_limited");
            return;
        }

        this.inviteRateLimiter.recordInvite(actor.getUUID(), hiveId, target.getUUID(), nowTick);
        boolean issuedByNonLeaderAdmin = !hive.isLeader(actor.getUUID()) && HiveMindCommand.canUseCommands(actor);
        this.ctx.pendingInvites()
            .computeIfAbsent(target.getUUID(), ignored -> new LinkedHashMap<>())
            .put(hiveId, new HiveMindContexts.PendingInvite(
                hiveId,
                actor.getUUID(),
                issuedByNonLeaderAdmin,
                nowTick,
                nowTick + INVITE_TTL_TICKS
            ));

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
            hive.clearPlayerRemainders(targetUuid);
            hive.removeKnownMember(targetUuid);
            if (targetUuid.equals(hive.getLeaderUuid())) {
                hive.setLeader(actor.getUUID(), actor.getGameProfile().name());
                pruneInvalidInvitesForHive(hiveId, hive, currentGameTime());
            }
            if (HiveMindConfig.isAllowNoHiveEnabled()) {
                if (onlineTarget != null) {
                    this.ctx.teamLifecycle().wipeAndRespawnPlayerSolo(onlineTarget);
                } else {
                    data.addSoloPlayer(targetUuid);
                    data.removePersonalState(targetUuid);
                    data.markPendingSoloWipe(targetUuid);
                    onPlayerHiveChanged(targetUuid);
                }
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
        pruneInvalidInvitesForHive(hiveId, hive, currentGameTime());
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
            pruneInvitesForHive(hiveId);
            pruneJoinRequestsForHive(hiveId);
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
            pruneInvalidInvitesForHive(oldHiveId, oldHive, currentGameTime());
        }
        String oldTeamName = oldHiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        PlayerTeam oldTeam = scoreboard.getPlayerTeam(oldTeamName);
        if (oldTeam != null) {
            scoreboard.removePlayerFromTeam(leavingPlayer.getScoreboardName(), oldTeam);
            if (oldTeam.getPlayers().isEmpty()) {
                scoreboard.removePlayerTeam(oldTeam);
                data.removeHive(oldHiveId);
                pruneInvitesForHive(oldHiveId);
                pruneJoinRequestsForHive(oldHiveId);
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

    private long currentGameTime() {
        MinecraftServer server = this.ctx.server();
        return server.overworld() != null ? server.overworld().getGameTime() : 0L;
    }

    private HiveMindContexts.@Nullable PendingInvite getValidPendingInvite(UUID playerUuid, String hiveId, long nowTick) {
        Map<String, HiveMindContexts.PendingInvite> invites = this.ctx.pendingInvites().get(playerUuid);
        if (invites == null || hiveId == null) {
            return null;
        }
        HiveMindContexts.PendingInvite invite = invites.get(hiveId);
        if (invite == null) {
            return null;
        }
        MinecraftServer server = this.ctx.server();
        if (!isInviteValid(server, server.getScoreboard(), this.ctx.data(), invite, nowTick)) {
            return null;
        }
        return invite;
    }

    private boolean isInviteValid(
        MinecraftServer server,
        ServerScoreboard scoreboard,
        HiveMindData data,
        HiveMindContexts.PendingInvite invite,
        long nowTick
    ) {
        if (invite.isExpired(nowTick)) {
            return false;
        }
        String hiveId = invite.hiveId();
        if (hiveId == null || !hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return false;
        }
        String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        if (scoreboard.getPlayerTeam(teamName) == null) {
            return false;
        }
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || hive.isOrphaned()) {
            return false;
        }
        if (invite.issuedByAdmin()) {
            ServerPlayer issuer = server.getPlayerList().getPlayer(invite.issuerUuid());
            return issuer != null && HiveMindCommand.canUseCommands(issuer);
        }
        HiveInvitePermission perm = hive.effectiveSettings().invitePermission();
        if (perm == HiveInvitePermission.ADMIN_ONLY) {
            return false;
        }
        if (hive.isLeader(invite.issuerUuid())) {
            return true;
        }
        if (perm == HiveInvitePermission.ANY_MEMBER) {
            ServerPlayer onlineIssuer = server.getPlayerList().getPlayer(invite.issuerUuid());
            if (onlineIssuer != null) {
                return hiveId.equals(this.ctx.resolvePlayerHiveIdOrNull(onlineIssuer));
            }
            String knownName = hive.getKnownMembers().get(invite.issuerUuid());
            if (knownName != null) {
                PlayerTeam team = scoreboard.getPlayerTeam(teamName);
                return team != null && team.getPlayers().contains(knownName);
            }
        }
        return false;
    }

    private void handleRequestJoin(ServerPlayer actor, String targetHiveId) {
        if (targetHiveId == null || !targetHiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            sendError(actor, "hivemind.gui.error.hive_not_found");
            return;
        }
        String teamName = targetHiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam targetTeam = scoreboard.getPlayerTeam(teamName);
        HiveMindData data = this.ctx.data();
        HiveMind targetHive = data.getIfPresent(targetHiveId);
        if (targetTeam == null || targetHive == null || targetHive.isOrphaned()) {
            sendError(actor, "hivemind.gui.error.hive_not_found");
            syncStateToPlayer(actor);
            return;
        }
        if (!targetHive.isManaged() && !HiveMindCommand.canUseCommands(actor)) {
            sendError(actor, "hivemind.gui.error.unmanaged_team", displayName(targetHiveId));
            syncStateToPlayer(actor);
            return;
        }
        String currentHiveId = this.ctx.resolvePlayerHiveIdOrNull(actor);
        if (targetHiveId.equals(currentHiveId)) {
            syncStateToPlayer(actor);
            return;
        }
        if (currentHiveId != null && !ensureCanDepart(actor, currentHiveId)) {
            return;
        }
        long nowTick = currentGameTime();
        if (getValidPendingInvite(actor.getUUID(), targetHiveId, nowTick) != null) {
            clearPendingInvite(actor.getUUID(), targetHiveId);
            forceJoinFromInvite(actor, targetHiveId);
            return;
        }
        Map<UUID, HiveMindContexts.JoinRequest> hiveRequests = this.ctx.pendingJoinRequests().get(targetHiveId);
        if (hiveRequests != null) {
            HiveMindContexts.JoinRequest existing = hiveRequests.get(actor.getUUID());
            if (existing != null) {
                if (isJoinRequestValid(server, scoreboard, data, existing, nowTick)) {
                    sendError(actor, "hivemind.gui.error.join_request_already_pending", displayName(targetHiveId));
                    syncStateToPlayer(actor);
                    return;
                }
                clearJoinRequest(targetHiveId, actor.getUUID());
                hiveRequests = this.ctx.pendingJoinRequests().get(targetHiveId);
            }
            if (hiveRequests != null && hiveRequests.size() >= MAX_PENDING_REQUESTS_PER_HIVE) {
                sendError(actor, "hivemind.gui.error.join_request_rate_limited");
                return;
            }
        }
        if (!this.joinRequestRateLimiter.canSendInvite(actor.getUUID(), targetHiveId, actor.getUUID(), nowTick)) {
            sendError(actor, "hivemind.gui.error.join_request_rate_limited");
            return;
        }

        this.joinRequestRateLimiter.recordInvite(actor.getUUID(), targetHiveId, actor.getUUID(), nowTick);
        this.ctx.pendingJoinRequests()
            .computeIfAbsent(targetHiveId, ignored -> new LinkedHashMap<>())
            .put(actor.getUUID(), new HiveMindContexts.JoinRequest(
                targetHiveId,
                actor.getUUID(),
                actor.getGameProfile().name(),
                nowTick,
                nowTick + INVITE_TTL_TICKS,
                currentHiveId,
                currentHiveId != null && isLastTeamMember(actor, currentHiveId, scoreboard)
            ));

        sendInfo(actor, "hivemind.gui.info.join_request_sent", displayName(targetHiveId));
        for (ServerPlayer member : this.ctx.getOnlineMembers(targetHiveId)) {
            if (canAcceptJoinRequests(member, targetHive)) {
                sendInfo(member, "hivemind.gui.info.join_request_received", actor.getGameProfile().name(), displayName(targetHiveId));
            }
        }
        syncStateToPlayer(actor);
        syncStateToHive(targetHiveId);
    }

    private void handleApproveJoinRequest(ServerPlayer actor, @Nullable UUID requesterUuid) {
        String hiveId = this.ctx.resolvePlayerHiveIdOrNull(actor);
        if (hiveId == null || HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || !canAcceptJoinRequests(actor, hive)) {
            sendError(actor, "hivemind.gui.error.invite_not_allowed");
            syncStateToPlayer(actor);
            return;
        }
        if (requesterUuid == null) {
            return;
        }
        Map<UUID, HiveMindContexts.JoinRequest> requests = this.ctx.pendingJoinRequests().get(hiveId);
        HiveMindContexts.JoinRequest request = requests != null ? requests.get(requesterUuid) : null;
        MinecraftServer server = this.ctx.server();
        if (request == null || !isJoinRequestValid(server, server.getScoreboard(), data, request, currentGameTime())) {
            clearJoinRequest(hiveId, requesterUuid);
            sendError(actor, "hivemind.gui.error.join_request_expired");
            syncStateToHive(hiveId);
            return;
        }
        ServerPlayer requester = server.getPlayerList().getPlayer(requesterUuid);
        if (requester == null) {
            clearJoinRequest(hiveId, requesterUuid);
            sendError(actor, "hivemind.gui.error.player_offline");
            syncStateToHive(hiveId);
            return;
        }
        String requesterHiveId = this.ctx.resolvePlayerHiveIdOrNull(requester);
        if (!java.util.Objects.equals(requesterHiveId, request.originHiveId())) {
            // The requester moved since asking; their consent covered leaving the old Hive only (BL-022.02).
            clearJoinRequest(hiveId, requesterUuid);
            sendError(actor, "hivemind.gui.error.join_request_expired");
            syncStateToHive(hiveId);
            syncStateToPlayer(requester);
            return;
        }
        if (requesterHiveId != null
            && !request.originDeletionAcknowledged()
            && isLastTeamMember(requester, requesterHiveId, server.getScoreboard())) {
            // Approving now would delete the requester's Hive (and its shared items) without them having agreed.
            clearJoinRequest(hiveId, requesterUuid);
            sendError(actor, "hivemind.gui.error.join_request_would_delete_hive", requester.getGameProfile().name());
            sendError(requester, "hivemind.gui.error.join_request_rerequest", displayName(hiveId), displayName(requesterHiveId));
            syncStateToHive(hiveId);
            syncStateToPlayer(requester);
            return;
        }
        if (requesterHiveId != null && !ensureCanDepart(requester, requesterHiveId)) {
            clearJoinRequest(hiveId, requesterUuid);
            sendError(actor, "hivemind.gui.error.unmanaged_team_locked", displayName(requesterHiveId));
            syncStateToHive(hiveId);
            return;
        }
        clearJoinRequest(hiveId, requesterUuid);
        clearPendingInvite(requesterUuid, hiveId);
        sendInfo(actor, "hivemind.gui.info.join_request_approved", requester.getGameProfile().name(), displayName(hiveId));
        forceJoinFromInvite(requester, hiveId);
    }

    private void handleDenyJoinRequest(ServerPlayer actor, @Nullable UUID requesterUuid) {
        String hiveId = this.ctx.resolvePlayerHiveIdOrNull(actor);
        if (hiveId == null || HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            sendError(actor, "hivemind.gui.error.cannot_manage_world");
            return;
        }
        HiveMindData data = this.ctx.data();
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || !canAcceptJoinRequests(actor, hive)) {
            sendError(actor, "hivemind.gui.error.invite_not_allowed");
            syncStateToPlayer(actor);
            return;
        }
        if (requesterUuid == null) {
            return;
        }
        clearJoinRequest(hiveId, requesterUuid);
        ServerPlayer requester = this.ctx.server().getPlayerList().getPlayer(requesterUuid);
        if (requester != null) {
            sendInfo(requester, "hivemind.gui.info.join_request_denied", displayName(hiveId));
            syncStateToPlayer(requester);
        }
        syncStateToHive(hiveId);
    }

    private boolean isJoinRequestValid(
        MinecraftServer server,
        ServerScoreboard scoreboard,
        HiveMindData data,
        HiveMindContexts.JoinRequest request,
        long nowTick
    ) {
        if (request.isExpired(nowTick)) {
            return false;
        }
        String hiveId = request.hiveId();
        if (hiveId == null || !hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return false;
        }
        String teamName = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        if (scoreboard.getPlayerTeam(teamName) == null) {
            return false;
        }
        HiveMind hive = data.getIfPresent(hiveId);
        if (hive == null || hive.isOrphaned()) {
            return false;
        }
        ServerPlayer requester = server.getPlayerList().getPlayer(request.requesterUuid());
        if (requester == null) {
            return false;
        }
        return !hiveId.equals(this.ctx.resolvePlayerHiveIdOrNull(requester));
    }

    private void clearJoinRequest(String hiveId, UUID requesterUuid) {
        Map<UUID, HiveMindContexts.JoinRequest> requests = this.ctx.pendingJoinRequests().get(hiveId);
        if (requests != null) {
            requests.remove(requesterUuid);
            if (requests.isEmpty()) {
                this.ctx.pendingJoinRequests().remove(hiveId);
            }
        }
    }

    private void pruneJoinRequestsForHive(String hiveId) {
        Map<UUID, HiveMindContexts.JoinRequest> removed = this.ctx.pendingJoinRequests().remove(hiveId);
        if (removed != null) {
            this.pendingStateSyncPlayers.addAll(removed.keySet());
        }
    }

    private void pruneJoinRequestsForPlayer(UUID playerUuid) {
        Iterator<Map.Entry<String, Map<UUID, HiveMindContexts.JoinRequest>>> it =
            this.ctx.pendingJoinRequests().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Map<UUID, HiveMindContexts.JoinRequest>> entry = it.next();
            if (entry.getValue().remove(playerUuid) != null) {
                this.pendingStateSyncHives.add(entry.getKey());
            }
            if (entry.getValue().isEmpty()) {
                it.remove();
            }
        }
    }

    private void pruneExpiredAndInvalidJoinRequests(long nowTick) {
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();
        Iterator<Map.Entry<String, Map<UUID, HiveMindContexts.JoinRequest>>> outer =
            this.ctx.pendingJoinRequests().entrySet().iterator();
        while (outer.hasNext()) {
            Map.Entry<String, Map<UUID, HiveMindContexts.JoinRequest>> entry = outer.next();
            String hiveId = entry.getKey();
            Iterator<Map.Entry<UUID, HiveMindContexts.JoinRequest>> inner = entry.getValue().entrySet().iterator();
            boolean changed = false;
            while (inner.hasNext()) {
                Map.Entry<UUID, HiveMindContexts.JoinRequest> reqEntry = inner.next();
                if (!isJoinRequestValid(server, scoreboard, data, reqEntry.getValue(), nowTick)) {
                    inner.remove();
                    this.pendingStateSyncPlayers.add(reqEntry.getKey());
                    changed = true;
                }
            }
            if (changed) {
                this.pendingStateSyncHives.add(hiveId);
            }
            if (entry.getValue().isEmpty()) {
                outer.remove();
            }
        }
    }

    private void clearPendingInvite(UUID playerUuid, String hiveId) {
        Map<String, HiveMindContexts.PendingInvite> invites = this.ctx.pendingInvites().get(playerUuid);
        if (invites != null) {
            invites.remove(hiveId);
            if (invites.isEmpty()) {
                this.ctx.pendingInvites().remove(playerUuid);
            }
        }
    }

    private void pruneInvitesForHive(String hiveId) {
        Iterator<Map.Entry<UUID, Map<String, HiveMindContexts.PendingInvite>>> it =
            this.ctx.pendingInvites().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Map<String, HiveMindContexts.PendingInvite>> entry = it.next();
            if (entry.getValue().remove(hiveId) != null) {
                this.pendingStateSyncPlayers.add(entry.getKey());
            }
            if (entry.getValue().isEmpty()) {
                it.remove();
            }
        }
    }

    private void pruneInvalidInvitesForHive(String hiveId, HiveMind hive, long nowTick) {
        MinecraftServer server = this.ctx.server();
        Iterator<Map.Entry<UUID, Map<String, HiveMindContexts.PendingInvite>>> it =
            this.ctx.pendingInvites().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Map<String, HiveMindContexts.PendingInvite>> entry = it.next();
            HiveMindContexts.PendingInvite invite = entry.getValue().get(hiveId);
            if (invite != null && !isInviteValid(server, server.getScoreboard(), this.ctx.data(), invite, nowTick)) {
                entry.getValue().remove(hiveId);
                this.pendingStateSyncPlayers.add(entry.getKey());
                if (entry.getValue().isEmpty()) {
                    it.remove();
                }
            }
        }
    }

    private void pruneExpiredAndInvalidInvites(long nowTick) {
        MinecraftServer server = this.ctx.server();
        ServerScoreboard scoreboard = server.getScoreboard();
        HiveMindData data = this.ctx.data();
        Iterator<Map.Entry<UUID, Map<String, HiveMindContexts.PendingInvite>>> outer =
            this.ctx.pendingInvites().entrySet().iterator();
        while (outer.hasNext()) {
            Map.Entry<UUID, Map<String, HiveMindContexts.PendingInvite>> entry = outer.next();
            boolean changed = entry.getValue().values().removeIf(
                invite -> !isInviteValid(server, scoreboard, data, invite, nowTick)
            );
            if (changed) {
                this.pendingStateSyncPlayers.add(entry.getKey());
            }
            if (entry.getValue().isEmpty()) {
                outer.remove();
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

    /**
     * Per-actor burst rate limiter and per-(hive, target) resend cooldown for Hive invitations.
     * Prevents chat spam and invitation flooding from modified clients.
     */
    static final class InviteRateLimiter {
        private record InvitePairKey(UUID actorUuid, String hiveId, UUID targetUuid) {
        }

        private final Map<UUID, Deque<Long>> recentByActor = new HashMap<>();
        private final Map<InvitePairKey, Long> lastSentByPair = new HashMap<>();

        boolean canSendInvite(UUID actorUuid, String hiveId, UUID targetUuid, long nowTick) {
            Long lastPairTick = this.lastSentByPair.get(new InvitePairKey(actorUuid, hiveId, targetUuid));
            if (lastPairTick != null && nowTick - lastPairTick < INVITE_RESEND_COOLDOWN_TICKS) {
                return false;
            }
            Deque<Long> recent = this.recentByActor.get(actorUuid);
            if (recent == null) {
                return true;
            }
            pruneActorWindow(recent, nowTick);
            return recent.size() < MAX_INVITES_PER_WINDOW;
        }

        void recordInvite(UUID actorUuid, String hiveId, UUID targetUuid, long nowTick) {
            if (this.lastSentByPair.size() > 1024) {
                this.lastSentByPair.entrySet().removeIf(
                    entry -> nowTick - entry.getValue() >= INVITE_RESEND_COOLDOWN_TICKS
                );
            }
            Deque<Long> recent = this.recentByActor.computeIfAbsent(actorUuid, ignored -> new ArrayDeque<>());
            pruneActorWindow(recent, nowTick);
            recent.addLast(nowTick);
            this.lastSentByPair.put(new InvitePairKey(actorUuid, hiveId, targetUuid), nowTick);
        }

        private static void pruneActorWindow(Deque<Long> recent, long nowTick) {
            while (!recent.isEmpty() && nowTick - recent.peekFirst() >= INVITE_RATE_WINDOW_TICKS) {
                recent.removeFirst();
            }
        }

        void clear() {
            this.recentByActor.clear();
            this.lastSentByPair.clear();
        }
    }
}
