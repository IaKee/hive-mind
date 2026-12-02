package net.iakee.hivemind;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.iakee.hivemind.command.HiveMindCommand;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMindCoordinator;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.core.PersonalInventoryState;
import net.iakee.hivemind.core.service.HiveManagementService;
import net.iakee.hivemind.core.service.HiveMindContexts;
import net.iakee.hivemind.network.HiveMindGroundSleepPayload;
import net.iakee.hivemind.network.HiveMindHiveActionPayload;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.iakee.hivemind.network.HiveMindUpdateWorldHiveConfigPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static net.iakee.hivemind.HiveMindTestSupport.cleanupPlayers;
import static net.iakee.hivemind.HiveMindTestSupport.spawnTestPlayer;
import static net.iakee.hivemind.HiveMindTestSupport.spawnTestPlayerWithChannel;
import static net.iakee.hivemind.HiveMindTestSupport.spawnTestPlayerWithUuid;

/**
 * Server GameTests for per-Hive management, password/invite access, offline-persistent leadership,
 * non-leader authority enforcement, per-Hive sharing isolation, and late-join groundSleep sync.
 */
public final class HiveManagementGameTests {
    @GameTest
    public void createJoinPasswordInviteKickAndOfflineLeaderPersistenceWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leader = spawnTestPlayer(server, level, "HiveLeader");
        ServerPlayer guest = spawnTestPlayer(server, level, "HiveGuest");
        ServerPlayer outsider = spawnTestPlayer(server, level, "HiveOutsider");

        boolean prevAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        HiveMindConfig.applyWorldHiveConfig(
            HiveMindConfig.getDefaultHiveName(),
            HiveMindConfig.getDefaultHiveJoinMode(),
            HiveMindConfig.getDefaultHiveMembers(),
            false
        );
        try {
            // Everyone starts in default "world" hive when no custom hive exists.
            helper.assertTrue(
                HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(leader))
                    && HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(guest)),
                "Players without a team must default to shared world hive"
            );

            // Create password-protected hive "Alpha".
            HiveMindManager.handleCreateHive(leader, "Alpha", HivePrivacyMode.PASSWORD, "secret123");
            String alphaId = HiveMindData.TEAM_HIVE_PREFIX + "Alpha";
            helper.assertTrue(alphaId.equals(HiveMindManager.getHiveId(leader)), "Creator must switch into Alpha");
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(guest)),
                "Other players must remain in world hive");

            HiveMind alpha = HiveMindData.get(server).getIfPresent(alphaId);
            helper.assertTrue(alpha != null && alpha.isLeader(leader.getUUID()), "Creator must be Alpha leader");

            // Wrong password is rejected cleanly.
            HiveMindManager.handleJoinHive(guest, alphaId, "wrong");
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(guest)),
                "Wrong password must keep player in world hive");

            // Correct password joins Alpha.
            HiveMindManager.handleJoinHive(guest, alphaId, "secret123");
            helper.assertTrue(alphaId.equals(HiveMindManager.getHiveId(guest)),
                "Correct password must allow joining Alpha");

            // Switch Alpha to INVITE_ONLY and verify non-leader cannot update metadata or settings.
            HiveMindManager.handleUpdateHiveMeta(guest, alphaId, HivePrivacyMode.OPEN, false, "");
            helper.assertTrue(alpha.getPrivacyMode() == HivePrivacyMode.PASSWORD,
                "Non-leader must not be allowed to change hive privacy mode");

            HiveMindManager.handleUpdateHiveMeta(leader, alphaId, HivePrivacyMode.INVITE_ONLY, false, "");
            helper.assertTrue(alpha.getPrivacyMode() == HivePrivacyMode.INVITE_ONLY,
                "Leader must be able to switch hive to INVITE_ONLY");

            HiveMindManager.handleJoinHive(outsider, alphaId, "secret123");
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(outsider)),
                "Outsider without invite cannot join INVITE_ONLY hive");

            // Invite outsider and accept.
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.INVITE_PLAYER, outsider.getUUID(), "")
            );
            HiveMindManager.handleHiveAction(
                outsider,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.ACCEPT_INVITE, null, alphaId)
            );
            helper.assertTrue(alphaId.equals(HiveMindManager.getHiveId(outsider)),
                "Accepted invitation must allow outsider to join INVITE_ONLY hive");

            // Offline leader retains leadership after disconnect/reconnect.
            UUID leaderUuid = leader.getUUID();
            server.getPlayerList().remove(leader);
            leader = null;
            helper.assertTrue(leaderUuid.equals(alpha.getLeaderUuid()),
                "Disconnecting must preserve offline leader UUID on the hive");
            ServerPlayer rejoinedLeader = spawnTestPlayerWithUuid(server, level, leaderUuid, "HiveLeader");
            leader = rejoinedLeader;
            helper.assertTrue(alpha.isLeader(rejoinedLeader.getUUID()) && alphaId.equals(HiveMindManager.getHiveId(rejoinedLeader)),
                "Reconnecting offline leader must remain Alpha leader");

            // With solo play enabled, kicking must match voluntary leave: detach and wipe carried state.
            outsider.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
            outsider.getEnderChestInventory().setItem(0, new ItemStack(Items.ENDER_PEARL, 4));
            outsider.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            outsider.setExperienceLevels(7);
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.getDefaultHiveName(),
                HiveMindConfig.getDefaultHiveJoinMode(),
                HiveMindConfig.getDefaultHiveMembers(),
                true
            );
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.KICK_MEMBER, outsider.getUUID(), "")
            );
            helper.assertTrue(HiveMindData.get(server).isSoloPlayer(outsider.getUUID()),
                "Kicked member must enter solo state when solo play is enabled");
            helper.assertTrue(outsider.getInventory().isEmpty()
                    && outsider.getEnderChestInventory().isEmpty()
                    && outsider.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                    && outsider.experienceLevel == 0,
                "Kicking a member must wipe inventory, Ender Chest, equipment, and XP like voluntary leave");
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.getDefaultHiveName(),
                HiveMindConfig.getDefaultHiveJoinMode(),
                HiveMindConfig.getDefaultHiveMembers(),
                false
            );

            // Leader leaves voluntarily -> transfers leadership to remaining member (guest).
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, "")
            );
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(leader)),
                "Leaving custom hive returns player to world");
            helper.assertTrue(alpha.isLeader(guest.getUUID()),
                "Voluntary departure of leader must transfer leadership to remaining member");

            // Last member leaves -> cleans up custom hive and team.
            HiveMindManager.handleHiveAction(
                guest,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, "")
            );
            helper.assertTrue(server.getScoreboard().getPlayerTeam("Alpha") == null,
                "Empty custom hive team should be removed when last member leaves");

            helper.succeed();
        } finally {
            cleanupPlayers(server, leader, guest, outsider);
            HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + "Alpha");
            var alphaTeam = server.getScoreboard().getPlayerTeam("Alpha");
            if (alphaTeam != null) {
                server.getScoreboard().removePlayerTeam(alphaTeam);
            }
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.getDefaultHiveName(),
                HiveMindConfig.getDefaultHiveJoinMode(),
                HiveMindConfig.getDefaultHiveMembers(),
                prevAllowNoHive
            );
        }
    }

    @GameTest
    public void perHiveSettingsIsolateAffinityBetweenCustomAndWorldHives(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        ServerPlayer worldA = spawnTestPlayer(server, level, "WorldIsoA");
        ServerPlayer worldB = spawnTestPlayer(server, level, "WorldIsoB");
        ServerPlayer customLeader = spawnTestPlayer(server, level, "CustomIsoA");
        ServerPlayer customMember = spawnTestPlayer(server, level, "CustomIsoB");

        try {
            HiveMindConfig.setAffinityPercent(100);
            HiveMindManager.onConfigChanged(server);

            HiveMindManager.handleCreateHive(customLeader, "IsoTeam", HivePrivacyMode.OPEN, "");
            String customHiveId = HiveMindData.TEAM_HIVE_PREFIX + "IsoTeam";
            HiveMindManager.handleJoinHive(customMember, customHiveId, "");

            // Non-leader cannot update IsoTeam settings.
            HiveMindManager.handleUpdateSettings(customMember, customHiveId, HiveSettings.defaults().withAffinity(25));
            helper.assertTrue(
                HiveMindManager.effectiveSettingsForPlayer(customMember).affinity() == 100,
                "Non-leader must be blocked from altering IsoTeam settings"
            );

            // Leader sets IsoTeam affinity to 50% (partial bond); world hive stays at 100%!
            HiveMindManager.handleUpdateSettings(customLeader, customHiveId, HiveSettings.defaults().withAffinity(50));
            helper.assertTrue(
                HiveMindManager.effectiveSettingsForPlayer(customLeader).affinity() == 50
                    && HiveMindManager.effectiveSettingsForPlayer(worldA).affinity() == 100,
                "IsoTeam affinity 50% must not affect default world hive (100%)"
            );

            // Damage 4.0 to CustomIsoA at 50% affinity shares ~2.0 HP instead of full death-linked equality.
            float customBStart = customMember.getHealth();
            customLeader.hurtServer(level, level.damageSources().generic(), 4.0F);
            helper.assertTrue(
                Math.abs((customBStart - customMember.getHealth()) - 2.0F) < 0.05F,
                "Custom hive at 50% affinity must share 50% of damage"
            );

            // Damage 4.0 to WorldIsoA at 100% affinity keeps 100% damage sharing for worldB.
            float worldBStart = worldB.getHealth();
            worldA.hurtServer(level, level.damageSources().generic(), 4.0F);
            helper.assertTrue(
                Math.abs((worldBStart - worldB.getHealth()) - 4.0F) < 0.05F,
                "World hive at 100% affinity must keep 100% damage sharing"
            );

            helper.succeed();
        } finally {
            cleanupPlayers(server, worldA, worldB, customLeader, customMember);
            HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + "IsoTeam");
            var team = server.getScoreboard().getPlayerTeam("IsoTeam");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindConfig.setAffinityPercent(prevAffinity);
            HiveMindManager.onConfigChanged(server);
        }
    }

    @GameTest
    public void lateJoinPlayerReceivesActiveGroundSleepPayload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer sleeper = spawnTestPlayer(server, level, "GroundSleeper");
        ServerPlayer lateJoiner = null;
        List<HiveMindGroundSleepPayload> payloads = new ArrayList<>();

        try {
            HiveMindNetworking.setTestFeedObserver((recipient, payload) -> {
                if (payload instanceof HiveMindGroundSleepPayload sleepPayload
                    && "LateSleepViewer".equals(recipient.getGameProfile().name())) {
                    payloads.add(sleepPayload);
                }
            });
            ((HiveLivingEntityAccess) sleeper).hivemind$setGroundSleeping(true, Direction.EAST);
            var joinHandle = spawnTestPlayerWithChannel(server, level, "LateSleepViewer");
            lateJoiner = joinHandle.player();

            boolean sawSleeper = payloads.stream().anyMatch(p ->
                p.entityId() == sleeper.getId()
                    && p.groundSleeping()
                    && p.orientation() == Direction.EAST
            );
            helper.assertTrue(sawSleeper, "Late-joining player must receive active groundSleep payload for existing sleeper");
            helper.succeed();
        } finally {
            HiveMindNetworking.setTestFeedObserver(null);
            ((HiveLivingEntityAccess) sleeper).hivemind$setGroundSleeping(false, null);
            cleanupPlayers(server, sleeper, lateJoiner);
        }
    }

    /**
     * BL-021.03 / .06 / .01: admin-assigned /team teams are locked for non-admins, kicking a member that is not
     * on the team no longer throws, and the state sync flags when leaving would delete the hive.
     */
    @GameTest
    public void unmanagedTeamsStaleKickAndLastMemberFlagAreGuarded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerScoreboard scoreboard = server.getScoreboard();
        ServerPlayer red = spawnTestPlayer(server, level, "AdmRedPlayer");
        ServerPlayer wanderer = spawnTestPlayer(server, level, "AdmWanderer");
        ServerPlayer leader = spawnTestPlayer(server, level, "GammaLead");
        String redId = HiveMindData.TEAM_HIVE_PREFIX + "AdmRedTeam";
        String gammaId = HiveMindData.TEAM_HIVE_PREFIX + "GammaHive";

        try {
            PlayerTeam redTeam = scoreboard.addPlayerTeam("AdmRedTeam");
            scoreboard.addPlayerToTeam(red.getScoreboardName(), redTeam);
            helper.assertTrue(redId.equals(HiveMindManager.getHiveId(red)), "Admin must be able to assign a vanilla team");

            HiveMindManager.handleJoinHive(wanderer, redId, "");
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(wanderer)),
                "Non-admin must not join an unmanaged /team team through the GUI");

            HiveMindManager.handleHiveAction(red, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, ""));
            helper.assertTrue(redId.equals(HiveMindManager.getHiveId(red)),
                "Non-admin must not leave an admin-assigned team through the GUI");
            HiveMindManager.handleCreateHive(red, "AdmEscape", HivePrivacyMode.OPEN, "");
            helper.assertTrue(redId.equals(HiveMindManager.getHiveId(red)) && scoreboard.getPlayerTeam("AdmEscape") == null,
                "Non-admin must not escape an admin-assigned team by creating a hive");

            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");
            boolean redListed = coordinator.hiveManagement().buildStateSyncPayload(wanderer).hives().stream()
                .anyMatch(h -> h.hiveId().equals(redId));
            helper.assertFalse(redListed, "Unmanaged teams must be hidden from non-admin hive lists");
            helper.assertFalse(coordinator.hiveManagement().buildStateSyncPayload(red).currentHiveManaged(),
                "State sync must report the current team as unmanaged");

            HiveMindManager.handleCreateHive(leader, "GammaHive", HivePrivacyMode.OPEN, "");
            HiveMind gamma = HiveMindData.get(server).getIfPresent(gammaId);
            helper.assertTrue(gamma != null && gamma.isManaged(), "GUI-created hive must be managed");
            helper.assertTrue(coordinator.hiveManagement().buildStateSyncPayload(leader).departureDeletesHive(),
                "Sole member must be warned that leaving deletes the hive");

            HiveMindManager.handleJoinHive(wanderer, gammaId, "");
            helper.assertTrue(gammaId.equals(HiveMindManager.getHiveId(wanderer)), "Open managed hive must be joinable");
            helper.assertFalse(coordinator.hiveManagement().buildStateSyncPayload(leader).departureDeletesHive(),
                "Leaving must not be flagged as destructive while other members remain");

            // Ghost: known member whose scoreboard entry is not on the team (stale name / left via /team leave).
            UUID ghostUuid = UUID.randomUUID();
            gamma.recordKnownMember(ghostUuid, "GammaGhost");
            HiveMindManager.handleHiveAction(leader, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.KICK_MEMBER, ghostUuid, ""));
            helper.assertFalse(gamma.getKnownMembers().containsKey(ghostUuid),
                "Kicking a known member that is not on the team must remove it without throwing");

            // Online player from another team (e.g. UUID sent by a modified client) must be rejected, not thrown on.
            HiveMindManager.handleHiveAction(leader, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.KICK_MEMBER, red.getUUID(), ""));
            helper.assertTrue(redId.equals(HiveMindManager.getHiveId(red)),
                "Kicking a player of another team must not move them");

            helper.succeed();
        } finally {
            cleanupPlayers(server, red, wanderer, leader);
            for (String teamName : List.of("AdmRedTeam", "AdmEscape", "GammaHive")) {
                PlayerTeam team = scoreboard.getPlayerTeam(teamName);
                if (team != null) {
                    scoreboard.removePlayerTeam(team);
                }
                HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + teamName);
            }
        }
    }

    /**
     * BL-021.14: repeated wrong passwords trigger per-player rate-limiting cooldown without blocking other players.
     */
    @GameTest
    public void passwordRateLimitBlocksBruteForcePerPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leader = spawnTestPlayer(server, level, "VaultLead");
        ServerPlayer brute = spawnTestPlayer(server, level, "VaultBrute");
        ServerPlayer normal = spawnTestPlayer(server, level, "VaultNormal");
        String vaultId = HiveMindData.TEAM_HIVE_PREFIX + "Vault";

        try {
            HiveMindManager.handleCreateHive(leader, "Vault", HivePrivacyMode.PASSWORD, "vaultpass");
            HiveMind vault = HiveMindData.get(server).getIfPresent(vaultId);
            helper.assertTrue(vault != null && !vault.isLegacyPasswordHash(), "New hive password must use PBKDF2 hash");

            HiveMindManager.handleJoinHive(brute, vaultId, "bad1");
            HiveMindManager.handleJoinHive(brute, vaultId, "bad2");
            HiveMindManager.handleJoinHive(brute, vaultId, "bad3");
            // 4th attempt during cooldown must fail even with the correct password.
            HiveMindManager.handleJoinHive(brute, vaultId, "vaultpass");
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(brute)),
                "Rate-limited player must be blocked during cooldown even with correct password");

            // Another player is unaffected and can join with the correct password.
            HiveMindManager.handleJoinHive(normal, vaultId, "vaultpass");
            helper.assertTrue(vaultId.equals(HiveMindManager.getHiveId(normal)),
                "Unaffected player must still be able to join password-protected hive");

            helper.succeed();
        } finally {
            cleanupPlayers(server, leader, brute, normal);
            var team = server.getScoreboard().getPlayerTeam("Vault");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(vaultId);
        }
    }

    /**
     * BL-021.09 / .16 / .19: world GUI settings deltas merge cleanly, drop unsynced slot items at OP's feet,
     * and allow OP to update server-wide visitorTutorialToasts.
     */
    @GameTest
    public void worldGuiSettingsDeltasInitiatorDropAndVisitorToastsWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        HiveSettings prevSettings = HiveMindConfig.toHiveSettings();
        boolean prevToasts = HiveMindConfig.isVisitorTutorialToastsEnabled();
        ServerPlayer admin = spawnTestPlayer(server, level, "WorldGuiOp");
        ServerPlayer guest = spawnTestPlayer(server, level, "WorldGuiGuest");

        try {
            server.getPlayerList().op(admin.nameAndId());
            BlockPos dropCheckPos = helper.absolutePos(new BlockPos(2, 2, 2));
            admin.teleportTo(dropCheckPos.getX() + 0.5D, dropCheckPos.getY(), dropCheckPos.getZ() + 0.5D);
            guest.teleportTo(dropCheckPos.getX() + 10.5D, dropCheckPos.getY(), dropCheckPos.getZ() + 0.5D);
            admin.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));

            // Non-OP cannot update global visitorTutorialToasts.
            HiveMindManager.handleUpdateVisitorToasts(guest, false);
            helper.assertTrue(HiveMindConfig.isVisitorTutorialToastsEnabled(),
                "Non-OP must not be able to modify visitorTutorialToasts");

            // OP disables visitorTutorialToasts and syncHelmet via delta payload -> helmet drops at OP's feet (BL-021.19).
            HiveMindManager.handleUpdateVisitorToasts(admin, false);
            helper.assertFalse(HiveMindConfig.isVisitorTutorialToastsEnabled(),
                "OP must be able to update visitorTutorialToasts");

            HiveMindManager.handleUpdateSettings(
                admin,
                HiveMindUpdateSettingsPayload.booleanDelta(HiveMindData.DEFAULT_HIVE_ID, HiveMindConfig.KEY_SYNC_HELMET, false)
            );
            HiveMindManager.handleUpdateSettings(
                admin,
                HiveMindUpdateSettingsPayload.booleanDelta(HiveMindData.DEFAULT_HIVE_ID, HiveMindConfig.KEY_SYNC_EFFECTS, false)
            );

            HiveSettings updated = HiveMindConfig.toHiveSettings();
            helper.assertFalse(updated.syncHelmet(), "Delta update must disable syncHelmet");
            helper.assertFalse(updated.syncEffects(), "Second delta update must preserve earlier syncHelmet change");

            List<ItemEntity> droppedHelmets = level.getEntitiesOfClass(
                ItemEntity.class,
                new AABB(dropCheckPos).inflate(3.0D),
                e -> e.getItem().is(Items.DIAMOND_HELMET)
            );
            helper.assertFalse(droppedHelmets.isEmpty(),
                "Disabling world syncHelmet via GUI must drop the unsynced helmet at the OP initiator's feet");
            droppedHelmets.forEach(Entity::discard);

            helper.succeed();
        } finally {
            server.getPlayerList().deop(admin.nameAndId());
            cleanupPlayers(server, admin, guest);
            HiveMindConfig.applyHiveSettings(prevSettings);
            HiveMindConfig.setVisitorTutorialToasts(prevToasts);
            HiveMindManager.onConfigChanged(server);
        }
    }

    /**
     * BL-021.11 / .13 / .28: member ordering places the leader first even when offline,
     * multiple state mutations in the same tick coalesce into a single sync per affected player,
     * custom-hive settings updates do not fan out to outsiders, and buildInviteList is read-only.
     */
    @GameTest
    public void memberOrderingCoalescedTickSyncAndReadOnlyInviteBuildWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leader = spawnTestPlayer(server, level, "OrderLead");
        ServerPlayer member = spawnTestPlayer(server, level, "OrderAlpha");
        ServerPlayer outsider = spawnTestPlayer(server, level, "OrderWorld");
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "OrderHive";
        List<ServerPlayer> syncRecipients = new ArrayList<>();

        try {
            HiveMindManager.handleCreateHive(leader, "OrderHive", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleJoinHive(member, hiveId, "");
            HiveMindManager.onEndServerTick(server);

            // BL-021.11: verify leader first (even when offline), online before offline.
            HiveMind hive = HiveMindData.get(server).getIfPresent(hiveId);
            helper.assertTrue(hive != null, "OrderHive must exist");
            UUID offlineMemberUuid = UUID.randomUUID();
            hive.recordKnownMember(offlineMemberUuid, "AardvarkOffline");

            UUID leaderUuid = leader.getUUID();
            server.getPlayerList().remove(leader);
            leader = null;

            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");
            HiveMindStateSyncPayload memberPayload = coordinator.hiveManagement().buildStateSyncPayload(member);
            helper.assertTrue(
                List.of("OrderLead", "OrderAlpha", "AardvarkOffline").equals(
                    memberPayload.currentMembers().stream().map(HiveMindStateSyncPayload.MemberSummary::name).toList()
                ),
                "Leader must come first even when offline, followed by online members then offline members"
            );

            leader = spawnTestPlayerWithUuid(server, level, leaderUuid, "OrderLead");
            HiveMindManager.onEndServerTick(server);

            // BL-021.13: coalesce multiple mutations in a single tick into at most 1 payload per player.
            HiveMindNetworking.setTestStateSyncObserver((recipient, payload) -> syncRecipients.add(recipient));
            HiveMindManager.handleUpdateHiveMeta(leader, hiveId, HivePrivacyMode.PASSWORD, true, "pass123");
            HiveMindManager.handleUpdateSettings(
                leader,
                HiveMindUpdateSettingsPayload.booleanDelta(hiveId, HiveMindConfig.KEY_SYNC_EFFECTS, false)
            );
            coordinator.hiveManagement().syncStateToAll();
            helper.assertTrue(syncRecipients.isEmpty(), "Syncs must coalesce until end-of-tick flush");

            HiveMindManager.onEndServerTick(server);
            long leaderPackets = syncRecipients.stream().filter(p -> p.getUUID().equals(leaderUuid)).count();
            long memberPackets = syncRecipients.stream().filter(p -> p.getUUID().equals(member.getUUID())).count();
            helper.assertTrue(leaderPackets == 1L && memberPackets == 1L,
                "Multiple mutations in one tick must coalesce into 1 sync packet per affected player");

            // Custom-hive settings delta (when already customSettings=true) must not sync unrelated world players.
            syncRecipients.clear();
            HiveMindManager.handleUpdateSettings(
                leader,
                HiveMindUpdateSettingsPayload.booleanDelta(hiveId, HiveMindConfig.KEY_SYNC_HOTBAR, false)
            );
            HiveMindManager.onEndServerTick(server);
            boolean outsiderReceived = syncRecipients.stream().anyMatch(p -> p.getUUID().equals(outsider.getUUID()));
            helper.assertFalse(outsiderReceived, "Custom-hive settings update must not fan out to outsiders");

            // BL-021.28: buildStateSyncPayload must not mutate pendingInvites even when a team was removed,
            // and disbanding/team removal must leave no empty inner maps.
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.INVITE_PLAYER, outsider.getUUID(), "")
            );
            PlayerTeam orderTeam = server.getScoreboard().getPlayerTeam("OrderHive");
            helper.assertTrue(orderTeam != null, "OrderHive scoreboard team must exist");
            // Remove via scoreboard directly? No, test read-only buildInviteList with a synthetic stale entry first:
            long nowTick = server.overworld().getGameTime();
            coordinator.pendingInvites()
                .computeIfAbsent(outsider.getUUID(), ignored -> new java.util.LinkedHashMap<>())
                .put(HiveMindData.TEAM_HIVE_PREFIX + "GhostMissingTeam", new HiveMindContexts.PendingInvite(
                    HiveMindData.TEAM_HIVE_PREFIX + "GhostMissingTeam",
                    leaderUuid,
                    false,
                    nowTick,
                    nowTick + 1000L
                ));
            HiveMindStateSyncPayload outsiderPayload = coordinator.hiveManagement().buildStateSyncPayload(outsider);
            helper.assertTrue(
                outsiderPayload.pendingInvites().stream().noneMatch(i -> i.hiveId().endsWith("GhostMissingTeam")),
                "Missing team invite must be filtered from payload"
            );
            helper.assertTrue(
                coordinator.pendingInvites().get(outsider.getUUID()).containsKey(HiveMindData.TEAM_HIVE_PREFIX + "GhostMissingTeam"),
                "buildInviteList must remain read-only and not mutate pendingInvites"
            );

            // Disband cleans up invites and removes empty map entries.
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.DISBAND, null, hiveId)
            );
            HiveMindManager.onEndServerTick(server);
            helper.assertFalse(
                coordinator.pendingInvites().containsKey(outsider.getUUID())
                    && coordinator.pendingInvites().get(outsider.getUUID()).containsKey(hiveId),
                "Disbanding hive must remove its pending invites"
            );

            helper.succeed();
        } finally {
            HiveMindNetworking.setTestStateSyncObserver(null);
            cleanupPlayers(server, leader, member, outsider);
            var team = server.getScoreboard().getPlayerTeam("OrderHive");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            if (coordinator != null) {
                coordinator.pendingInvites().clear();
            }
        }
    }

    /**
     * BL-021.18: invitations expire after TTL, enforce resend/rate limits, and become invalid when the
     * issuer loses Hive leadership.
     */
    @GameTest
    public void invitesExpireRespectLimitsAndInvalidateOnLeaderChange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leader = spawnTestPlayer(server, level, "InvLead");
        ServerPlayer successor = spawnTestPlayer(server, level, "InvSucc");
        ServerPlayer guest = spawnTestPlayer(server, level, "InvGuest");
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "InviteHive";

        try {
            HiveMindManager.handleCreateHive(leader, "InviteHive", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleJoinHive(successor, hiveId, "");
            helper.assertTrue(hiveId.equals(HiveMindManager.getHiveId(successor)), "Successor must join InviteHive");
            HiveMindManager.handleUpdateHiveMeta(leader, hiveId, HivePrivacyMode.INVITE_ONLY, false, "");
            HiveMindManager.handleUpdateSettings(
                leader,
                new HiveMindUpdateSettingsPayload(
                    hiveId,
                    HiveSettings.defaults().withInvitePermission(HiveInvitePermission.LEADER_ONLY)
                )
            );
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");

            // 1. Leader invites guest; duplicate invite while active is rejected without refreshing/resetting.
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.INVITE_PLAYER, guest.getUUID(), "")
            );
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(guest).pendingInvites().size() == 1,
                "Guest must see 1 valid pending invite"
            );
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.INVITE_PLAYER, guest.getUUID(), "")
            );
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(guest).pendingInvites().size() == 1,
                "Duplicate invite must not create extra entries"
            );

            // 2. Leader transfers leadership to successor -> old leader's invite is invalidated immediately.
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.PROMOTE_LEADER, successor.getUUID(), "")
            );
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(guest).pendingInvites().isEmpty(),
                "Invite issued by former leader must become invalid after leadership transfer"
            );
            HiveMindManager.handleHiveAction(
                guest,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.ACCEPT_INVITE, null, hiveId)
            );
            helper.assertTrue(
                HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(guest)),
                "Guest must not accept an invite whose issuer lost leadership"
            );

            // 3. New leader invites guest -> valid; guest declines -> immediate resend is blocked by cooldown.
            HiveMindManager.handleHiveAction(
                successor,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.INVITE_PLAYER, guest.getUUID(), "")
            );
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(guest).pendingInvites().size() == 1,
                "New leader must be able to invite guest"
            );
            HiveMindManager.handleHiveAction(
                guest,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.DECLINE_INVITE, null, hiveId)
            );
            HiveMindManager.handleHiveAction(
                successor,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.INVITE_PLAYER, guest.getUUID(), "")
            );
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(guest).pendingInvites().isEmpty(),
                "Immediate resend after decline must be blocked by invite cooldown"
            );

            // 4. Invite expiration: seed an invite at current tick + 1 and advance onEndServerTick past TTL.
            long nowTick = server.overworld().getGameTime();
            coordinator.pendingInvites()
                .computeIfAbsent(guest.getUUID(), ignored -> new java.util.LinkedHashMap<>())
                .put(hiveId, new HiveMindContexts.PendingInvite(hiveId, successor.getUUID(), false, nowTick, nowTick + 2L));
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(guest).pendingInvites().size() == 1,
                "Unexpired invite must be visible"
            );
            coordinator.hiveManagement().onEndServerTick(nowTick + 2L);
            helper.assertFalse(
                coordinator.pendingInvites().containsKey(guest.getUUID()),
                "Expired invite must be pruned at end of tick and empty map removed"
            );
            HiveMindManager.handleHiveAction(
                guest,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.ACCEPT_INVITE, null, hiveId)
            );
            helper.assertTrue(
                HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(guest)),
                "Guest must not accept an expired invite"
            );

            helper.succeed();
        } finally {
            cleanupPlayers(server, leader, successor, guest);
            var team = server.getScoreboard().getPlayerTeam("InviteHive");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            if (coordinator != null) {
                coordinator.pendingInvites().clear();
            }
        }
    }

    @GameTest
    public void adminCommandHiveSettingsInspectEditAndInheritWork(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        ServerPlayer leader = spawnTestPlayer(server, level, "CmdLeader");
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "CmdHive";
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        boolean prevHotbar = HiveMindConfig.isSyncHotbarEnabled();

        try {
            HiveMindManager.handleCreateHive(leader, "CmdHive", HivePrivacyMode.OPEN, "");
            HiveMind hive = HiveMindData.get(server).getIfPresent(hiveId);
            helper.assertTrue(hive != null && hive.isCustomSettings(), "Created GUI hive must start with snapshotted custom settings");

            var commands = server.getCommands();
            var source = server.createCommandSourceStack();

            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive");
            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive affinity 65");
            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive syncHotbar false");
            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive hungerWeight 1.5");
            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive lavaDamageMode nx");
            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive sharedMobSoundFilter hostile");
            commands.performPrefixedCommand(source, "hivemind settings hive \"team:CmdHive\" sharedMobSoundVolume 40");

            helper.assertTrue(hive.isCustomSettings(), "Per-hive command edits must enable customSettings");
            HiveSettings updated = hive.effectiveSettings();
            helper.assertTrue(updated.affinity() == 65, "Per-hive affinity must update to 65");
            helper.assertFalse(updated.syncHotbar(), "Per-hive syncHotbar must update to false");
            helper.assertTrue(Math.abs(updated.hungerWeight() - 1.5F) < 0.01F, "Per-hive hungerWeight must update to 1.5");
            helper.assertTrue(
                updated.lavaDamageMode() == HiveMindConfig.MultiMemberScalingMode.MULTIPLICATIVE,
                "Per-hive lavaDamageMode must update to nx"
            );
            helper.assertTrue(
                updated.sharedMobSoundFilter() == HiveMindConfig.MobSoundFilter.HOSTILE,
                "Per-hive sharedMobSoundFilter must update to hostile"
            );
            helper.assertTrue(updated.sharedMobSoundVolume() == 40, "Quoted team:CmdHive syntax must update volume to 40");
            helper.assertTrue(
                HiveMindConfig.getAffinityPercent() == prevAffinity && HiveMindConfig.isSyncHotbarEnabled() == prevHotbar,
                "Per-hive command edits must not mutate global HiveMindConfig"
            );

            commands.performPrefixedCommand(source, "hivemind settings hive CmdHive inherit");
            helper.assertFalse(hive.isCustomSettings(), "inherit subcommand must clear customSettings");
            helper.assertTrue(
                hive.effectiveSettings().affinity() == prevAffinity && hive.effectiveSettings().syncHotbar() == prevHotbar,
                "Hive must inherit global settings again after inherit"
            );

            commands.performPrefixedCommand(source, "hivemind settings hive nonexistentHive affinity 50");
            helper.assertTrue(
                HiveMindData.get(server).getIfPresent(HiveMindData.TEAM_HIVE_PREFIX + "nonexistentHive") == null,
                "Targeting nonexistent hive must not create a hive"
            );

            commands.performPrefixedCommand(source, "hivemind settings hive default affinity 80");
            helper.assertTrue(
                HiveMindConfig.getAffinityPercent() == 80,
                "Targeting 'default' hive via command must update global HiveMindConfig"
            );

            helper.succeed();
        } finally {
            HiveMindConfig.setAffinityPercent(prevAffinity);
            HiveMindConfig.setSyncHotbar(prevHotbar);
            HiveMindManager.onConfigChanged(server);
            cleanupPlayers(server, leader);
            var team = server.getScoreboard().getPlayerTeam("CmdHive");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
        }
    }

    @GameTest
    public void defaultWorldHiveJoinModesAndSoloLeaveWipesEverything(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        String prevName = HiveMindConfig.getDefaultHiveName();
        DefaultHiveJoinMode prevMode = HiveMindConfig.getDefaultHiveJoinMode();
        String prevMembers = HiveMindConfig.getDefaultHiveMembers();
        boolean prevAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();

        ServerPlayer allowed = null;
        ServerPlayer excluded = null;
        try {
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.isVisitorTutorialToastsEnabled(),
                "SpawnWorld",
                DefaultHiveJoinMode.SELECTED,
                "AllowedGuy",
                true
            );
            HiveMindManager.onConfigChanged(server);

            allowed = spawnTestPlayer(server, level, "AllowedGuy");
            excluded = spawnTestPlayer(server, level, "ExcludedGuy");

            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");
            helper.assertTrue(
                HiveMindData.DEFAULT_HIVE_ID.equals(coordinator.resolvePlayerHiveIdOrNull(allowed)),
                "Selected player must start inside default world hive"
            );
            helper.assertTrue(
                coordinator.resolvePlayerHiveIdOrNull(excluded) == null,
                "Player missing from SELECTED default roster must start outside all hives (solo)"
            );
            helper.assertTrue(
                "SpawnWorld".equals(coordinator.hiveManagement().buildStateSyncPayload(allowed).defaultHiveName()),
                "Configured default world hive display name must be synced"
            );

            // Give items, armor, ender chest stack, and XP to AllowedGuy, then leave to solo
            allowed.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 12));
            allowed.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            allowed.getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD, 5));
            allowed.giveExperienceLevels(10);

            HiveMindManager.handleHiveAction(
                allowed,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, "")
            );

            helper.assertTrue(
                coordinator.resolvePlayerHiveIdOrNull(allowed) == null,
                "Leaving with allowNoHive=true must leave player outside all hives"
            );
            helper.assertTrue(allowed.getInventory().isEmpty(), "Solo leave must wipe all inventory and armor items");
            helper.assertTrue(allowed.getEnderChestInventory().isEmpty(), "Solo leave must wipe Ender Chest");
            helper.assertTrue(allowed.experienceLevel == 0 && allowed.totalExperience == 0, "Solo leave must wipe all XP");

            helper.succeed();
        } finally {
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.isVisitorTutorialToastsEnabled(),
                prevName,
                prevMode,
                prevMembers,
                prevAllowNoHive
            );
            HiveMindManager.onConfigChanged(server);
            if (allowed != null) {
                HiveMindData.get(server).removeSoloPlayer(allowed.getUUID());
            }
            if (excluded != null) {
                HiveMindData.get(server).removeSoloPlayer(excluded.getUUID());
            }
            cleanupPlayers(server, allowed, excluded);
        }
    }

    @GameTest
    public void defaultHiveNameRejectsExistingTeamAndHiveNames(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        String previousName = HiveMindConfig.getDefaultHiveName();
        DefaultHiveJoinMode previousMode = HiveMindConfig.getDefaultHiveJoinMode();
        String previousMembers = HiveMindConfig.getDefaultHiveMembers();
        boolean previousAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        boolean previousToasts = HiveMindConfig.isVisitorTutorialToastsEnabled();
        boolean previousKofi = HiveMindConfig.isShowKofiButtonEnabled();
        ServerPlayer admin = spawnTestPlayer(server, level, "NameCollisionOp");
        PlayerTeam conflictingTeam = null;
        String storedHiveId = HiveMindData.TEAM_HIVE_PREFIX + "StoredNameRecord";

        try {
            server.getPlayerList().op(admin.nameAndId());
            conflictingTeam = server.getScoreboard().addPlayerTeam("Taken_Team");
            HiveMind storedHive = HiveMindData.get(server).getOrCreate(storedHiveId);
            storedHive.setDisplayName("Stored Hive");
            storedHive.setManaged(true);

            HiveMindConfig.setDefaultHiveName("Original World");
            HiveMindCoordinator coordinator = HiveMindCoordinator.getOrCreate(server);
            coordinator.hiveManagement().handleUpdateWorldHiveConfig(
                admin,
                new HiveMindUpdateWorldHiveConfigPayload(
                    previousToasts,
                    "Taken Team",
                    previousMode,
                    previousMembers,
                    previousAllowNoHive,
                    previousKofi
                )
            );
            helper.assertTrue(
                "Original World".equals(HiveMindConfig.getDefaultHiveName()),
                "GUI payload must reject a global Hive name matching a scoreboard team"
            );

            coordinator.hiveManagement().handleUpdateWorldHiveConfig(
                admin,
                new HiveMindUpdateWorldHiveConfigPayload(
                    previousToasts,
                    "Stored_Hive",
                    previousMode,
                    previousMembers,
                    previousAllowNoHive,
                    previousKofi
                )
            );
            helper.assertTrue(
                "Original World".equals(HiveMindConfig.getDefaultHiveName()),
                "GUI payload must reject a global Hive name matching an active Hive display name"
            );

            server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack(),
                "hivemind settings defaultHiveName Taken Team"
            );
            helper.assertTrue(
                "Original World".equals(HiveMindConfig.getDefaultHiveName()),
                "Command must reject a global Hive name matching a scoreboard team"
            );

            coordinator.hiveManagement().handleUpdateWorldHiveConfig(
                admin,
                new HiveMindUpdateWorldHiveConfigPayload(
                    previousToasts,
                    "Unique World",
                    previousMode,
                    previousMembers,
                    previousAllowNoHive,
                    previousKofi
                )
            );
            helper.assertTrue(
                "Unique World".equals(HiveMindConfig.getDefaultHiveName()),
                "A unique global Hive name must still be accepted"
            );
            helper.succeed();
        } finally {
            HiveMindConfig.applyWorldHiveConfig(
                previousToasts,
                previousName,
                previousMode,
                previousMembers,
                previousAllowNoHive,
                previousKofi
            );
            HiveMindManager.onConfigChanged(server);
            if (conflictingTeam != null) {
                server.getScoreboard().removePlayerTeam(conflictingTeam);
            }
            HiveMindData.get(server).removeHive(storedHiveId);
            cleanupPlayers(server, admin);
        }
    }

    @GameTest
    public void concurrentSlotAndWorldConfigDeltasPreserveIndependentEdits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        String previousName = HiveMindConfig.getDefaultHiveName();
        DefaultHiveJoinMode previousMode = HiveMindConfig.getDefaultHiveJoinMode();
        String previousMembers = HiveMindConfig.getDefaultHiveMembers();
        boolean previousAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        boolean previousToasts = HiveMindConfig.isVisitorTutorialToastsEnabled();
        boolean previousKofi = HiveMindConfig.isShowKofiButtonEnabled();
        ServerPlayer admin = spawnTestPlayer(server, level, "ConcurrentDeltaOp");
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "ConcurrentDeltaHive";

        try {
            server.getPlayerList().op(admin.nameAndId());
            HiveMindManager.handleCreateHive(admin, "ConcurrentDeltaHive", HivePrivacyMode.OPEN, "");
            HiveMindConfig.SlotSyncState slotBaseline = HiveSettings.defaults().slotSyncState();
            HiveMindUpdateSettingsPayload firstEditor = HiveMindUpdateSettingsPayload.slotSyncDelta(
                hiveId,
                slotBaseline,
                slotBaseline.withInventorySlotSynced(0, false)
            );
            HiveMindUpdateSettingsPayload secondEditor = HiveMindUpdateSettingsPayload.slotSyncDelta(
                hiveId,
                slotBaseline,
                slotBaseline.withSetting(HiveMindConfig.KEY_SYNC_OFF_HAND, true)
            );
            HiveMindManager.handleUpdateSettings(admin, firstEditor);
            HiveMindManager.handleUpdateSettings(admin, secondEditor);

            HiveSettings mergedSlots = HiveMindData.get(server).getIfPresent(hiveId).effectiveSettings();
            helper.assertFalse(
                mergedSlots.slotSyncState().isInventorySlotSynced(0),
                "Second editor must not restore a slot changed by the first editor"
            );
            helper.assertTrue(
                mergedSlots.syncOffHand(),
                "First editor must not erase the independent equipment change from the second editor"
            );

            HiveMindConfig.applyWorldHiveConfig(
                previousToasts,
                "Concurrency World",
                DefaultHiveJoinMode.EVERYONE,
                "",
                false,
                previousKofi
            );
            HiveMindCoordinator coordinator = HiveMindCoordinator.getOrCreate(server);
            coordinator.hiveManagement().handleUpdateWorldHiveConfig(
                admin,
                new HiveMindUpdateWorldHiveConfigPayload(
                    previousToasts,
                    "Merged World",
                    DefaultHiveJoinMode.EVERYONE,
                    "",
                    false,
                    previousKofi,
                    HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_NAME
                )
            );
            coordinator.hiveManagement().handleUpdateWorldHiveConfig(
                admin,
                new HiveMindUpdateWorldHiveConfigPayload(
                    previousToasts,
                    "Concurrency World",
                    DefaultHiveJoinMode.EVERYONE,
                    "",
                    true,
                    previousKofi,
                    HiveMindUpdateWorldHiveConfigPayload.ALLOW_NO_HIVE
                )
            );
            helper.assertTrue(
                "Merged World".equals(HiveMindConfig.getDefaultHiveName()),
                "Allow-no-Hive delta must not restore the stale default Hive name"
            );
            helper.assertTrue(
                HiveMindConfig.isAllowNoHiveEnabled(),
                "Default Hive name delta must not erase the independent allow-no-Hive change"
            );
            helper.succeed();
        } finally {
            HiveMindConfig.applyWorldHiveConfig(
                previousToasts,
                previousName,
                previousMode,
                previousMembers,
                previousAllowNoHive,
                previousKofi
            );
            HiveMindManager.onConfigChanged(server);
            cleanupPlayers(server, admin);
            var team = server.getScoreboard().getPlayerTeam("ConcurrentDeltaHive");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
        }
    }

    @GameTest
    public void nonOpJoinRequestsAndInvitePermissionsWorkAcrossModes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leader = spawnTestPlayer(server, level, "ReqLead");
        ServerPlayer member = spawnTestPlayer(server, level, "ReqMember");
        ServerPlayer seeker = spawnTestPlayer(server, level, "ReqSeeker");
        ServerPlayer thirdParty = spawnTestPlayer(server, level, "ReqThird");
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "ReqHive";

        try {
            HiveMindManager.handleCreateHive(leader, "ReqHive", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleJoinHive(member, hiveId, "");
            HiveMindManager.handleUpdateHiveMeta(leader, hiveId, HivePrivacyMode.INVITE_ONLY, false, "");

            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");

            // Opt in to ANY_MEMBER: non-OP seeker requests join; non-leader member sees and approves it.
            HiveMindManager.handleUpdateSettings(
                leader,
                new HiveMindUpdateSettingsPayload(
                    hiveId,
                    HiveSettings.defaults().withInvitePermission(HiveInvitePermission.ANY_MEMBER)
                )
            );
            HiveMindManager.handleHiveAction(
                seeker,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.REQUEST_JOIN, null, hiveId)
            );
            HiveMindStateSyncPayload memberView = coordinator.hiveManagement().buildStateSyncPayload(member);
            helper.assertTrue(
                memberView.canManageJoinRequests() && memberView.pendingJoinRequests().size() == 1,
                "Under ANY_MEMBER, non-leader member must see incoming join request"
            );
            HiveMindManager.handleHiveAction(
                member,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.APPROVE_JOIN_REQUEST, seeker.getUUID(), "")
            );
            helper.assertTrue(hiveId.equals(HiveMindManager.getHiveId(seeker)), "Non-leader approval must admit requester");

            // Switch to LEADER_ONLY: non-leader member can neither approve nor invite
            HiveMindManager.handleUpdateSettings(
                leader,
                new HiveMindUpdateSettingsPayload(
                    hiveId,
                    HiveSettings.defaults().withInvitePermission(HiveInvitePermission.LEADER_ONLY)
                )
            );
            HiveMindManager.handleHiveAction(
                thirdParty,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.REQUEST_JOIN, null, hiveId)
            );
            HiveMindManager.handleHiveAction(
                member,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.APPROVE_JOIN_REQUEST, thirdParty.getUUID(), "")
            );
            helper.assertFalse(
                hiveId.equals(HiveMindManager.getHiveId(thirdParty)),
                "Under LEADER_ONLY, non-leader approval must be rejected"
            );
            HiveMindManager.handleHiveAction(
                leader,
                new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.APPROVE_JOIN_REQUEST, thirdParty.getUUID(), "")
            );
            helper.assertTrue(hiveId.equals(HiveMindManager.getHiveId(thirdParty)), "Under LEADER_ONLY, leader approval must work");

            // Switch to ADMIN_ONLY: even non-OP leader loses invite permission
            HiveMindManager.handleUpdateSettings(
                leader,
                new HiveMindUpdateSettingsPayload(
                    hiveId,
                    HiveSettings.defaults().withInvitePermission(HiveInvitePermission.ADMIN_ONLY)
                )
            );
            helper.assertFalse(
                coordinator.hiveManagement().buildStateSyncPayload(leader).canManageJoinRequests(),
                "Under ADMIN_ONLY, non-OP leader must not manage join requests"
            );

            helper.succeed();
        } finally {
            cleanupPlayers(server, leader, member, seeker, thirdParty);
            var team = server.getScoreboard().getPlayerTeam("ReqHive");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            if (coordinator != null) {
                coordinator.pendingInvites().clear();
                coordinator.pendingJoinRequests().clear();
            }
        }
    }

    @GameTest
    public void dynamicOpChangeImmediatelyTriggersStateSync(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer candidate = spawnTestPlayer(server, level, "OpCandidate");

        try {
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");
            helper.assertFalse(
                coordinator.hiveManagement().buildStateSyncPayload(candidate).isServerAdmin(),
                "Non-OP player must initially report isServerAdmin=false"
            );

            // Clear pending queue first
            coordinator.hiveManagement().onEndServerTick(server.overworld().getGameTime());

            server.getPlayerList().op(candidate.nameAndId());
            helper.assertTrue(
                coordinator.hiveManagement().buildStateSyncPayload(candidate).isServerAdmin(),
                "PlayerList.op must immediately flip synced isServerAdmin=true"
            );

            server.getPlayerList().deop(candidate.nameAndId());
            helper.assertFalse(
                coordinator.hiveManagement().buildStateSyncPayload(candidate).isServerAdmin(),
                "PlayerList.deop must immediately flip synced isServerAdmin=false"
            );
            helper.succeed();
        } finally {
            server.getPlayerList().deop(candidate.nameAndId());
            cleanupPlayers(server, candidate);
        }
    }

    @GameTest
    public void perSlotInventoryCommandAndSlotRoutingWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer admin = spawnTestPlayer(server, level, "SlotAdmin");
        ServerPlayer peer = spawnTestPlayer(server, level, "SlotPeer");
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "SlotHive";

        try {
            server.getPlayerList().op(admin.nameAndId());
            HiveMindManager.handleCreateHive(admin, "SlotHive", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleJoinHive(peer, hiveId, "");

            HiveMindData data = HiveMindData.get(server);
            HiveMind hive = data.getIfPresent(hiveId);
            helper.assertTrue(hive != null, "Custom SlotHive must exist");

            // Baseline: all 36 slots shared across admin and peer
            admin.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 2));
            admin.getInventory().setItem(9, new ItemStack(Items.EMERALD, 3));
            admin.getInventory().setItem(35, new ItemStack(Items.GOLD_INGOT, 4));
            helper.assertTrue(peer.getInventory().getItem(0).is(Items.DIAMOND), "Slot 0 must be shared initially");
            helper.assertTrue(peer.getInventory().getItem(9).is(Items.EMERALD), "Slot 9 must be shared initially");
            helper.assertTrue(peer.getInventory().getItem(35).is(Items.GOLD_INGOT), "Slot 35 must be shared initially");

            // Unshare slot 9 only via command
            server.getCommands().performPrefixedCommand(
                admin.createCommandSourceStack().withSuppressedOutput(),
                "hivemind settings hive \"team:SlotHive\" slots slot 9 false"
            );
            HiveSettings afterUnshare = data.getIfPresent(hiveId).effectiveSettings();
            helper.assertFalse(afterUnshare.isInventorySlotSynced(9), "Slot 9 must be unshared after command");
            helper.assertTrue(afterUnshare.isInventorySlotSynced(0), "Slot 0 must stay shared");
            helper.assertTrue(afterUnshare.isInventorySlotSynced(10), "Slot 10 must stay shared");
            helper.assertTrue(afterUnshare.isInventorySlotSynced(35), "Slot 35 must stay shared");
            helper.assertTrue(admin.getInventory().getItem(9).isEmpty(), "Canonical slot 9 must clear when unshared");
            helper.assertTrue(peer.getInventory().getItem(9).isEmpty(), "Peer slot 9 must clear when unshared");

            // Slot 9 now stores completely independent personal stacks, while slot 18 remains shared
            admin.getInventory().setItem(9, new ItemStack(Items.APPLE, 5));
            peer.getInventory().setItem(9, new ItemStack(Items.STICK, 7));
            helper.assertTrue(admin.getInventory().getItem(9).is(Items.APPLE), "Admin personal slot 9 must keep APPLE");
            helper.assertTrue(peer.getInventory().getItem(9).is(Items.STICK), "Peer personal slot 9 must keep STICK");

            admin.getInventory().setItem(18, new ItemStack(Items.IRON_INGOT, 6));
            helper.assertTrue(peer.getInventory().getItem(18).is(Items.IRON_INGOT), "Shared slot 18 must mirror across hive");

            // Row, preset, and set commands
            server.getCommands().performPrefixedCommand(
                admin.createCommandSourceStack().withSuppressedOutput(),
                "hivemind settings hive \"team:SlotHive\" slots row main false"
            );
            helper.assertTrue(
                data.getIfPresent(hiveId).effectiveSettings().syncedInventorySlotsMask() == HiveMindConfig.HOTBAR_SLOT_MASK,
                "row main false must leave only hotbar slots 0..8 synced"
            );

            server.getCommands().performPrefixedCommand(
                admin.createCommandSourceStack().withSuppressedOutput(),
                "hivemind settings hive \"team:SlotHive\" slots set 0-3,9-17,35"
            );
            helper.assertTrue(
                data.getIfPresent(hiveId).effectiveSettings().syncedInventorySlotsMask() == HiveSettings.parseSlotMask("0-3,9-17,35"),
                "slots set spec must update bitmask accurately"
            );

            server.getCommands().performPrefixedCommand(
                admin.createCommandSourceStack().withSuppressedOutput(),
                "hivemind settings hive \"team:SlotHive\" slots preset all"
            );
            helper.assertTrue(
                data.getIfPresent(hiveId).effectiveSettings().syncedInventorySlotsMask() == HiveMindConfig.ALL_INVENTORY_SLOTS_MASK,
                "preset all must re-enable all 36 slots"
            );

            // Command 'slots ui' must execute cleanly for OP
            server.getCommands().performPrefixedCommand(
                admin.createCommandSourceStack().withSuppressedOutput(),
                "hivemind settings hive \"team:SlotHive\" slots ui"
            );
            // Non-OP peer must be rejected on /hivemind settings
            helper.assertFalse(
                HiveMindCommand.canUseCommands(peer),
                "Non-OP member must not pass HiveMindCommand permission check"
            );

            helper.succeed();
        } finally {
            server.getPlayerList().deop(admin.nameAndId());
            cleanupPlayers(server, admin, peer);
            var team = server.getScoreboard().getPlayerTeam("SlotHive");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
        }
    }

    /**
     * BL-022.01: whatever a solo player gathered outside any Hive must be dropped at their feet on joining one,
     * instead of being discarded when the Hive's inventories replace theirs.
     */
    @GameTest
    public void soloBelongingsAreDroppedNotDiscardedWhenJoiningHive(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        String prevName = HiveMindConfig.getDefaultHiveName();
        DefaultHiveJoinMode prevMode = HiveMindConfig.getDefaultHiveJoinMode();
        String prevMembers = HiveMindConfig.getDefaultHiveMembers();
        boolean prevAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + "SoloLanding";
        ServerPlayer solo = spawnTestPlayer(server, level, "SoloCarrier");
        List<Entity> spawned = new ArrayList<>();
        try {
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.isVisitorTutorialToastsEnabled(), prevName, DefaultHiveJoinMode.EVERYONE, prevMembers, true
            );
            HiveMindManager.onConfigChanged(server);
            HiveMindManager.handleHiveAction(solo, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, ""));
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null && coordinator.resolvePlayerHiveIdOrNull(solo) == null, "Player must be solo");

            AABB area = solo.getBoundingBox().inflate(4.0D);
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(Entity::discard);
            level.getEntitiesOfClass(ExperienceOrb.class, area).forEach(Entity::discard);

            solo.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 7));
            solo.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            solo.getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD, 3));
            solo.giveExperienceLevels(5);

            HiveMindManager.handleCreateHive(solo, "SoloLanding", HivePrivacyMode.OPEN, "");
            helper.assertTrue(hiveId.equals(HiveMindManager.getHiveId(solo)), "Solo player must now be in the new Hive");

            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, area);
            spawned.addAll(drops);
            List<ExperienceOrb> orbs = level.getEntitiesOfClass(ExperienceOrb.class, area);
            spawned.addAll(orbs);
            int diamonds = drops.stream().filter(e -> e.getItem().is(Items.DIAMOND)).mapToInt(e -> e.getItem().getCount()).sum();
            int emeralds = drops.stream().filter(e -> e.getItem().is(Items.EMERALD)).mapToInt(e -> e.getItem().getCount()).sum();
            boolean chestplate = drops.stream().anyMatch(e -> e.getItem().is(Items.IRON_CHESTPLATE));
            helper.assertTrue(diamonds == 7, "Solo inventory diamonds must be dropped, not discarded (got " + diamonds + ")");
            helper.assertTrue(chestplate, "Solo armor must be dropped, not discarded");
            helper.assertTrue(emeralds == 3, "Solo Ender Chest contents must be dropped, not discarded (got " + emeralds + ")");
            helper.assertTrue(!orbs.isEmpty(), "Solo XP must be dropped as experience orbs");
            helper.succeed();
        } finally {
            spawned.forEach(Entity::discard);
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.isVisitorTutorialToastsEnabled(), prevName, prevMode, prevMembers, prevAllowNoHive
            );
            HiveMindManager.onConfigChanged(server);
            HiveMindData.get(server).removeSoloPlayer(solo.getUUID());
            cleanupPlayers(server, solo);
            PlayerTeam team = server.getScoreboard().getPlayerTeam("SoloLanding");
            if (team != null) {
                server.getScoreboard().removePlayerTeam(team);
            }
            HiveMindData.get(server).removeHive(hiveId);
        }
    }

    /**
     * BL-022.02: a join request must not survive the requester moving to another Hive, and approving it must never
     * delete the requester's current Hive unless they agreed to that when asking.
     */
    @GameTest
    public void staleJoinRequestNeverMovesRequesterOrDeletesTheirHive(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leaderA = spawnTestPlayer(server, level, "StaleLeadA");
        ServerPlayer ownerB = spawnTestPlayer(server, level, "StaleLeadB");
        ServerPlayer seeker = spawnTestPlayer(server, level, "StaleSeeker");
        String hiveA = HiveMindData.TEAM_HIVE_PREFIX + "StaleA";
        String hiveB = HiveMindData.TEAM_HIVE_PREFIX + "StaleB";
        boolean previousAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        HiveMindConfig.applyWorldHiveConfig(
            HiveMindConfig.getDefaultHiveName(),
            HiveMindConfig.getDefaultHiveJoinMode(),
            HiveMindConfig.getDefaultHiveMembers(),
            false
        );
        try {
            helper.assertFalse(HiveMindConfig.isAllowNoHiveEnabled(), "Test expects allowNoHive=false (leaving returns to default)");
            HiveMindManager.handleCreateHive(leaderA, "StaleA", HivePrivacyMode.INVITE_ONLY, "");
            HiveMindManager.handleCreateHive(ownerB, "StaleB", HivePrivacyMode.OPEN, "");
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");

            // 1. Request A from the default Hive, then move to B: the request must be dropped.
            HiveMindManager.handleHiveAction(seeker, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.REQUEST_JOIN, null, hiveA));
            helper.assertTrue(
                coordinator.pendingJoinRequests().getOrDefault(hiveA, java.util.Map.of()).containsKey(seeker.getUUID()),
                "Request to A must be pending"
            );
            HiveMindManager.handleJoinHive(seeker, hiveB, "");
            helper.assertTrue(hiveB.equals(HiveMindManager.getHiveId(seeker)), "Seeker must be in B");
            helper.assertFalse(
                coordinator.pendingJoinRequests().getOrDefault(hiveA, java.util.Map.of()).containsKey(seeker.getUUID()),
                "Changing Hive must drop the outgoing request made from the previous Hive"
            );
            HiveMindManager.handleHiveAction(leaderA, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.APPROVE_JOIN_REQUEST, seeker.getUUID(), ""));
            helper.assertTrue(hiveB.equals(HiveMindManager.getHiveId(seeker)), "Approving a dropped request must not move the seeker");

            // 2. Request A from B while B still has another member, then become B's last member before approval.
            HiveMindManager.handleHiveAction(seeker, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.REQUEST_JOIN, null, hiveA));
            HiveMindManager.handleHiveAction(ownerB, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, ""));
            helper.assertTrue(!hiveB.equals(HiveMindManager.getHiveId(ownerB)), "Owner must have left B");
            HiveMindManager.handleHiveAction(leaderA, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.APPROVE_JOIN_REQUEST, seeker.getUUID(), ""));
            helper.assertTrue(hiveB.equals(HiveMindManager.getHiveId(seeker)), "Approval must not move the seeker out of B");
            helper.assertTrue(
                HiveMindData.get(server).getIfPresent(hiveB) != null && server.getScoreboard().getPlayerTeam("StaleB") != null,
                "B and its shared state must still exist"
            );
            helper.assertFalse(
                coordinator.pendingJoinRequests().getOrDefault(hiveA, java.util.Map.of()).containsKey(seeker.getUUID()),
                "The refused request must be cleared so the seeker can ask again knowingly"
            );
            helper.succeed();
        } finally {
            cleanupPlayers(server, leaderA, ownerB, seeker);
            for (String name : List.of("StaleA", "StaleB")) {
                PlayerTeam team = server.getScoreboard().getPlayerTeam(name);
                if (team != null) {
                    server.getScoreboard().removePlayerTeam(team);
                }
                HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + name);
            }
            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            if (coordinator != null) {
                coordinator.pendingJoinRequests().clear();
            }
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.getDefaultHiveName(),
                HiveMindConfig.getDefaultHiveJoinMode(),
                HiveMindConfig.getDefaultHiveMembers(),
                previousAllowNoHive
            );
        }
    }

    /**
     * BL-021.23 / BL-022.03: switching between Hives with opposite slot rules keeps the old Hive's shared stack
     * parked in that Hive, while personal stacks newly covered by the destination Hive are dropped, never hidden.
     */
    @GameTest
    public void enteringHiveDropsPersonalItemsForSlotsItShares(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leaderA = spawnTestPlayer(server, level, "EntryLeadA");
        ServerPlayer leaderB = spawnTestPlayer(server, level, "EntryLeadB");
        ServerPlayer mover = spawnTestPlayer(server, level, "EntryMover");
        String hiveA = HiveMindData.TEAM_HIVE_PREFIX + "EntryA";
        String hiveB = HiveMindData.TEAM_HIVE_PREFIX + "EntryB";
        List<Entity> spawned = new ArrayList<>();
        try {
            HiveMindManager.handleCreateHive(leaderA, "EntryA", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleCreateHive(leaderB, "EntryB", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleUpdateSettings(
                leaderA,
                new HiveMindUpdateSettingsPayload(hiveA, HiveSettings.defaults().withInventorySlotSynced(20, false))
            );
            HiveMindManager.handleUpdateSettings(
                leaderB,
                new HiveMindUpdateSettingsPayload(hiveB, HiveSettings.defaults().withInventorySlotSynced(19, false))
            );
            helper.assertFalse(HiveSettings.defaults().syncOffHand(), "Test expects offhand to be personal by default");
            leaderA.getInventory().setItem(19, new ItemStack(Items.DIAMOND, 4));
            HiveMindManager.handleJoinHive(mover, hiveA, "");

            helper.assertTrue(
                mover.getInventory().getItem(19).is(Items.DIAMOND)
                    && mover.getInventory().getItem(19).getCount() == 4,
                "Mover must see A's shared slot 19 before changing Hives"
            );
            mover.getInventory().setItem(20, new ItemStack(Items.GOLD_INGOT, 9));
            mover.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            helper.assertTrue(leaderA.getInventory().getItem(20).isEmpty(), "Slot 20 must be personal in A");

            BlockPos dropPos = helper.absolutePos(new BlockPos(2, 2, 2));
            mover.teleportTo(dropPos.getX() + 0.5, dropPos.getY(), dropPos.getZ() + 0.5);
            AABB area = mover.getBoundingBox().inflate(4.0D);
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(Entity::discard);

            // B shares slot 20, keeps slot 19 and the offhand personal: A's slot 19 must remain parked in A.
            HiveMindManager.handleJoinHive(mover, hiveB, "");
            helper.assertTrue(hiveB.equals(HiveMindManager.getHiveId(mover)), "Mover must now be in B");

            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, area);
            spawned.addAll(drops);
            int gold = drops.stream().filter(e -> e.getItem().is(Items.GOLD_INGOT)).mapToInt(e -> e.getItem().getCount()).sum();
            helper.assertTrue(gold == 9, "Personal slot-20 gold must drop on entering B, which shares slot 20 (got " + gold + ")");
            helper.assertTrue(drops.stream().noneMatch(e -> e.getItem().is(Items.SHIELD)), "Offhand stays personal in B, so it must not drop");
            helper.assertTrue(mover.getOffhandItem().is(Items.SHIELD), "Personal offhand must remain with the player in B");
            helper.assertTrue(mover.getInventory().getItem(20).isEmpty(), "B's shared slot 20 must not show the old personal gold");
            helper.assertTrue(mover.getInventory().getItem(19).isEmpty(), "B's personal slot 19 must not inherit A's shared diamonds");
            helper.assertTrue(
                leaderA.getInventory().getItem(19).is(Items.DIAMOND)
                    && leaderA.getInventory().getItem(19).getCount() == 4,
                "A's shared diamonds must remain parked in A after the mover joins B"
            );
            helper.succeed();
        } finally {
            spawned.forEach(Entity::discard);
            cleanupPlayers(server, leaderA, leaderB, mover);
            for (String name : List.of("EntryA", "EntryB")) {
                PlayerTeam team = server.getScoreboard().getPlayerTeam(name);
                if (team != null) {
                    server.getScoreboard().removePlayerTeam(team);
                }
                HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + name);
            }
        }
    }

    /** BL-022.03: an admin can move an offline member to a Hive whose shared mask covers a personal stack. */
    @GameTest
    public void offlineTeamMoveDropsCoveredPersonalItemsOnNextLogin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leaderA = spawnTestPlayer(server, level, "OfflineEntryLeadA");
        ServerPlayer leaderB = spawnTestPlayer(server, level, "OfflineEntryLeadB");
        ServerPlayer mover = spawnTestPlayer(server, level, "OfflineEntryMover");
        UUID moverId = mover.getUUID();
        String moverName = mover.getScoreboardName();
        String hiveA = HiveMindData.TEAM_HIVE_PREFIX + "OfflineEntryA";
        String hiveB = HiveMindData.TEAM_HIVE_PREFIX + "OfflineEntryB";
        List<Entity> spawned = new ArrayList<>();
        try {
            HiveMindManager.handleCreateHive(leaderA, "OfflineEntryA", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleCreateHive(leaderB, "OfflineEntryB", HivePrivacyMode.OPEN, "");
            HiveMindManager.handleUpdateSettings(
                leaderA,
                new HiveMindUpdateSettingsPayload(hiveA, HiveSettings.defaults().withInventorySlotSynced(20, false))
            );
            HiveMindManager.handleJoinHive(mover, hiveA, "");
            ItemStack offlineToken = new ItemStack(Items.GOLD_INGOT, 7);
            offlineToken.set(DataComponents.CUSTOM_NAME, Component.literal("OfflineEntryToken"));
            mover.getInventory().setItem(20, offlineToken);

            server.getPlayerList().remove(mover);
            mover = null;
            PersonalInventoryState parked = HiveMindData.get(server).getPersonalStateIfPresent(moverId);
            helper.assertTrue(
                parked != null && parked.getItems().get(20).is(Items.GOLD_INGOT),
                "Offline member's personal slot must persist before the admin team move"
            );

            PlayerTeam destinationTeam = server.getScoreboard().getPlayerTeam("OfflineEntryB");
            helper.assertTrue(destinationTeam != null, "Destination team must exist");
            server.getScoreboard().addPlayerToTeam(moverName, destinationTeam);

            mover = spawnTestPlayerWithUuid(server, level, moverId, moverName);
            helper.assertTrue(hiveB.equals(HiveMindManager.getHiveId(mover)), "Reconnected member must attach to Hive B");
            AABB area = mover.getBoundingBox().inflate(4.0D);
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, area);
            spawned.addAll(drops);
            int gold = drops.stream()
                .filter(e -> {
                    Component customName = e.getItem().get(DataComponents.CUSTOM_NAME);
                    return customName != null && "OfflineEntryToken".equals(customName.getString());
                })
                .mapToInt(e -> e.getItem().getCount())
                .sum();
            helper.assertTrue(gold == 7,
                "Covered personal stack must drop at the offline member's feet on next login (got " + gold + ")");
            PersonalInventoryState after = HiveMindData.get(server).getPersonalStateIfPresent(moverId);
            helper.assertTrue(
                after == null || after.getItems().get(20).isEmpty(),
                "Dropped offline personal stack must be cleared from persistent state"
            );
            helper.succeed();
        } finally {
            spawned.forEach(Entity::discard);
            cleanupPlayers(server, leaderA, leaderB, mover);
            for (String name : List.of("OfflineEntryA", "OfflineEntryB")) {
                PlayerTeam team = server.getScoreboard().getPlayerTeam(name);
                if (team != null) {
                    server.getScoreboard().removePlayerTeam(team);
                }
                HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + name);
            }
            HiveMindData.get(server).removePersonalState(moverId);
        }
    }

    @GameTest
    public void phoneticNamingGlobalHiveDisplayAndSoloJoinWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer playerA = spawnTestPlayer(server, level, "PhoneticA");
        ServerPlayer playerB = spawnTestPlayer(server, level, "PhoneticB");
        boolean prevAllowNoHive = HiveMindConfig.isAllowNoHiveEnabled();
        try {
            helper.assertTrue(HiveMindConfig.isAllowNoHiveEnabled(), "allowNoHive must be enabled by default");
            helper.assertTrue(HiveMindConfig.isShowKofiButtonEnabled(), "showKofiButton must be enabled by default");

            String globalDisplay = net.iakee.hivemind.core.service.HiveManagementService.displayName(
                HiveMindData.DEFAULT_HIVE_ID,
                HiveMindData.get(server),
                server
            );
            String worldName = server.getWorldData().getLevelName();
            helper.assertTrue(
                globalDisplay.contains(worldName) && globalDisplay.endsWith(" Hive (Global)"),
                "Global hive display name must use world name with 'Hive (Global)' suffix, got: " + globalDisplay
            );

            // Blank name creates phonetic Alpha Hive -> team Alpha_Hive.
            HiveMindManager.handleCreateHive(playerA, "", HivePrivacyMode.OPEN, "");
            String alphaId = HiveMindData.TEAM_HIVE_PREFIX + "Alpha_Hive";
            helper.assertTrue(alphaId.equals(HiveMindManager.getHiveId(playerA)), "Blank name must create team:Alpha_Hive");
            HiveMind alphaHive = HiveMindData.get(server).getIfPresent(alphaId);
            helper.assertTrue(alphaHive != null && "Alpha Hive".equals(alphaHive.getDisplayName()), "Display name must be 'Alpha Hive'");
            helper.assertTrue(server.getScoreboard().getPlayerTeam("Alpha_Hive") != null, "Scoreboard team Alpha_Hive must exist");

            // Second blank name skips Alpha Hive and picks Bravo Hive.
            HiveMindManager.handleCreateHive(playerB, "", HivePrivacyMode.OPEN, "");
            String bravoId = HiveMindData.TEAM_HIVE_PREFIX + "Bravo_Hive";
            helper.assertTrue(bravoId.equals(HiveMindManager.getHiveId(playerB)), "Second blank name must create team:Bravo_Hive");

            // Leaving with allowNoHive=true moves playerA to Solo, and joining DEFAULT_HIVE_ID enters Global Hive.
            HiveMindManager.handleHiveAction(playerA, new HiveMindHiveActionPayload(HiveMindHiveActionPayload.Action.LEAVE, null, ""));
            helper.assertTrue(HiveMindData.NO_HIVE_ID.equals(HiveMindManager.getHiveId(playerA)), "Leaving with default allowNoHive=true must make player solo");
            HiveMindManager.handleJoinHive(playerA, HiveMindData.DEFAULT_HIVE_ID, "");
            helper.assertTrue(HiveMindData.DEFAULT_HIVE_ID.equals(HiveMindManager.getHiveId(playerA)), "Solo player must be able to join Global Hive");

            // Sync payload exposes member rosters for all Hives so anyone can observe without leaving.
            var coordinator = HiveMindCoordinator.getIfPresent(server);
            helper.assertTrue(coordinator != null, "Coordinator must exist");
            var payload = coordinator.hiveManagement().buildStateSyncPayload(playerA);
            var globalSummary = payload.hives().stream()
                .filter(h -> HiveMindData.DEFAULT_HIVE_ID.equals(h.hiveId()))
                .findFirst()
                .orElse(null);
            var bravoSummary = payload.hives().stream()
                .filter(h -> bravoId.equals(h.hiveId()))
                .findFirst()
                .orElse(null);
            helper.assertTrue(
                globalSummary != null
                    && globalDisplay.equals(globalSummary.displayName())
                    && globalSummary.members().stream().anyMatch(m -> playerA.getUUID().equals(m.uuid())),
                "Global Hive summary must include its display name and member roster"
            );
            helper.assertTrue(
                bravoSummary != null
                    && bravoSummary.members().stream().anyMatch(m -> playerB.getUUID().equals(m.uuid())),
                "Custom Hive summary must expose member roster to observers in other Hives"
            );

            helper.succeed();
        } finally {
            cleanupPlayers(server, playerA, playerB);
            for (String teamName : List.of("Alpha_Hive", "Bravo_Hive")) {
                PlayerTeam team = server.getScoreboard().getPlayerTeam(teamName);
                if (team != null) {
                    server.getScoreboard().removePlayerTeam(team);
                }
                HiveMindData.get(server).removeHive(HiveMindData.TEAM_HIVE_PREFIX + teamName);
            }
            HiveMindConfig.applyWorldHiveConfig(
                HiveMindConfig.getDefaultHiveName(),
                HiveMindConfig.getDefaultHiveJoinMode(),
                HiveMindConfig.getDefaultHiveMembers(),
                prevAllowNoHive
            );
        }
    }
}
