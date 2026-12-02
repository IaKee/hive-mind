package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.iakee.hivemind.HiveMindClient;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientSharedStorageState;
import net.iakee.hivemind.client.ClientUnderwaterState;
import net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen;
import net.iakee.hivemind.client.gui.HiveMindGroupListScreen;
import net.iakee.hivemind.client.gui.HiveMindHubScreen;
import net.iakee.hivemind.client.gui.HiveMindSettingsHubScreen;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindHandshakePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * End-to-end Dedicated Server + Local Client multiplayer tests covering:
 * - Default "world" Hive fallback when no custom hive exists
 * - Hidden sharing controls + visible Hive Management & Ko-fi links for non-OP/non-leader players
 * - Server rejection of unauthorized settings updates
 * - Custom Hive creation, Leader UI authority, per-Hive 50% affinity isolation vs world 100%
 * - Remote client effect prediction via ClientBondState (bug 2.1)
 * - Persistent offline Hive leader across disconnect & reconnect
 */
public final class DedicatedServerMultiplayerGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        Path configPath = HiveMindConfig.getConfigPath();
        boolean hadConfig = Files.exists(configPath);
        byte[] previousConfig = null;
        try {
            if (hadConfig) {
                previousConfig = Files.readAllBytes(configPath);
            }
        } catch (Exception e) {
            throw new AssertionError("Failed to snapshot config before dedicated server gametest", e);
        }

        try {
            HiveMindConfig.resetToDefaults();
            context.getInput().resizeWindow(854, 480);

            java.util.Properties serverProperties = new java.util.Properties();
            int serverPort;
            try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
                serverPort = socket.getLocalPort();
                serverProperties.setProperty("server-port", Integer.toString(serverPort));
            } catch (java.io.IOException e) {
                throw new AssertionError("Failed to allocate an ephemeral test server port", e);
            }
            try (TestDedicatedServerContext serverCtx = context.worldBuilder().createServer(serverProperties)) {
                UUID playerUuid;
                String squadHiveId = HiveMindData.TEAM_HIVE_PREFIX + "Squad";

                // Connection 1: Non-OP client connects to dedicated server.
                try (TestDedicatedServerConnection conn = serverCtx.connect()) {
                    conn.waitForChunksDownload();
                    conn.waitForClientboundPackets();
                    context.waitFor(mc -> ClientHiveState.isSynced() && ClientBondState.isSynced());

                    playerUuid = context.computeOnClient(mc -> mc.player.getUUID());

                    // 1. Default "world" hive and non-OP/non-leader UI restrictions.
                    context.runOnClient(mc -> {
                        if (!ClientHiveState.isWorldDefault()) {
                            throw new AssertionError("Expected fresh client to join default 'world' Hive");
                        }
                        if (ClientHiveState.isServerAdmin() || ClientHiveState.isCurrentHiveLeader()
                            || ClientHiveState.canEditCurrentHiveSettings(mc)) {
                            throw new AssertionError("Non-OP player in 'world' must NOT have settings authority");
                        }
                        if (ClientBondState.getEffectsPercent() != 100) {
                            throw new AssertionError("Default world Hive must sync 100% bond to client");
                        }
                    });

                    // Non-OP in "world" opening Settings hub is redirected to Hives and cannot see Settings tab.
                    context.setScreen(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        return new HiveMindSettingsHubScreen(mc.gui.screen());
                    });
                    context.waitForScreen(HiveMindSettingsHubScreen.class);
                    context.runOnClient(mc -> {
                        HiveMindHubScreen screen = (HiveMindHubScreen) mc.gui.screen();
                        if (screen.getActiveTab() != HiveMindHubScreen.Tab.HIVES) {
                            throw new AssertionError("Non-OP player must be redirected away from Settings tab");
                        }
                        if (hasFooterButton(screen, "hivemind.gui.tab.settings")) {
                            throw new AssertionError("Non-OP player must not see Settings tab");
                        }
                        if (!hasFooterButton(screen, "hivemind.gui.tab.hives")) {
                            throw new AssertionError("Expected Hives tab in unified window");
                        }
                        if (!hasFooterButton(screen, "hivemind.settings.kofi")) {
                            throw new AssertionError("Expected Ko-fi button when showKofiButton=true");
                        }

                        // Unauthorized C2S settings mutation attempt for default world hive must be rejected by server.
                        ClientHiveActions.updateHiveSettings(HiveMindData.DEFAULT_HIVE_ID, HiveSettings.defaults().withAffinity(40));
                    });
                    conn.waitForServerboundPackets();
                    conn.waitForClientboundPackets();
                    serverCtx.runOnServer(server -> {
                        if (HiveMindConfig.getAffinityPercent() != 100) {
                            throw new AssertionError("Server must reject unauthorized settings change from non-OP client");
                        }
                    });

                    // 2. Open Hive Group Browser, create custom Hive "Squad" with password.
                    context.setScreen(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        return new HiveMindGroupListScreen(null);
                    });
                    context.waitForScreen(HiveMindGroupListScreen.class);
                    context.runOnClient(mc -> ClientHiveActions.createHive("Squad", HivePrivacyMode.PASSWORD, "pass123"));
                    conn.waitForServerboundPackets();
                    conn.waitForClientboundPackets();
                    context.waitFor(mc -> squadHiveId.equals(ClientHiveState.getCurrentHiveId()));

                    context.runOnClient(mc -> {
                        if (!ClientHiveState.isCurrentHiveLeader() || !ClientHiveState.canEditCurrentHiveSettings(mc)) {
                            throw new AssertionError("Hive creator must immediately hold Leader settings authority");
                        }
                    });

                    // Open Active Group screen & Settings hub as non-OP Hive Leader -> redirected to My Hive (no Settings tab).
                    context.setScreen(() -> new HiveMindActiveGroupScreen(null));
                    context.waitForScreen(HiveMindActiveGroupScreen.class);

                    context.setScreen(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        return new HiveMindSettingsHubScreen(mc.gui.screen());
                    });
                    context.waitForScreen(HiveMindSettingsHubScreen.class);
                    context.runOnClient(mc -> {
                        HiveMindHubScreen screen = (HiveMindHubScreen) mc.gui.screen();
                        if (screen.getActiveTab() != HiveMindHubScreen.Tab.MY_HIVE) {
                            throw new AssertionError("Non-OP Hive Leader must stay on My Hive instead of accessing Settings tab");
                        }
                        if (hasFooterButton(screen, "hivemind.gui.tab.settings")) {
                            throw new AssertionError("Non-OP player must not see Settings tab");
                        }
                        if (!hasFooterButton(screen, "hivemind.settings.kofi")) {
                            throw new AssertionError("Expected Ko-fi button for Hive Leader when showKofiButton=true");
                        }

                        // Leader sets Squad's per-hive affinity to 50%.
                        ClientHiveActions.updateHiveSettings(squadHiveId, HiveSettings.defaults().withAffinity(50));
                    });

                    conn.waitForServerboundPackets();
                    conn.waitForClientboundPackets();
                    context.waitFor(mc -> ClientBondState.getEffectsPercent() == 50);

                    // Verify bug 2.1 + per-hive isolation on dedicated server & remote client.
                    context.runOnClient(mc -> {
                        double clientFactor = HiveMindManager.getEffectiveReplicatedEffectFactor(mc.player);
                        if (Math.abs(clientFactor - 0.5D) > 1.0E-6D) {
                            throw new AssertionError(
                                "Remote client must predict 0.5 effect factor from ClientBondState, got " + clientFactor
                            );
                        }
                        mc.gui.setScreen(null);
                    });
                    serverCtx.runOnServer(server -> {
                        HiveMind squad = HiveMindData.get(server).getIfPresent(squadHiveId);
                        if (squad == null || squad.effectiveSettings().affinity() != 50) {
                            throw new AssertionError("Dedicated server Squad hive must persist custom affinity 50%");
                        }
                        if (HiveMindConfig.getAffinityPercent() != 100) {
                            throw new AssertionError("Custom hive update must NOT overwrite server default world affinity (100%)");
                        }
                    });
                }

                // 3. Offline leader persistence while client is disconnected.
                serverCtx.waitFor(server -> server.getPlayerList().getPlayer(playerUuid) == null);
                serverCtx.runOnServer(server -> {
                    HiveMind squad = HiveMindData.get(server).getIfPresent(squadHiveId);
                    if (squad == null || !playerUuid.equals(squad.getLeaderUuid())) {
                        throw new AssertionError("Disconnected leader must retain offline leadership on Squad hive");
                    }
                });

                // 4. Reconnect client and verify retained Squad leadership + 50% bond sync + leave back to world.
                try (TestDedicatedServerConnection reconnect = serverCtx.connect()) {
                    reconnect.waitForChunksDownload();
                    reconnect.waitForClientboundPackets();
                    context.waitFor(mc ->
                        ClientHiveState.isSynced()
                            && squadHiveId.equals(ClientHiveState.getCurrentHiveId())
                            && ClientBondState.getEffectsPercent() == 50
                    );

                    context.runOnClient(mc -> {
                        if (!ClientHiveState.isCurrentHiveLeader()) {
                            throw new AssertionError("Reconnecting offline leader must regain active leader status");
                        }
                        // Non-OP cannot toggle global visitorTutorialToasts.
                        ClientHiveActions.updateVisitorTutorialToasts(false);
                    });
                    reconnect.waitForServerboundPackets();
                    reconnect.waitForClientboundPackets();
                    serverCtx.runOnServer(server -> {
                        if (!HiveMindConfig.isVisitorTutorialToastsEnabled()) {
                            throw new AssertionError("Server must reject visitorTutorialToasts update from non-OP client");
                        }
                        var sp = server.getPlayerList().getPlayer(playerUuid);
                        if (sp != null) {
                            server.getPlayerList().op(sp.nameAndId());
                        }
                    });
                    // Wait for OP state sync and verify OP can toggle visitorTutorialToasts on dedicated server (BL-021.09).
                    context.runOnClient(mc -> ClientHiveActions.updateVisitorTutorialToasts(false));
                    reconnect.waitForServerboundPackets();
                    reconnect.waitForClientboundPackets();
                    context.waitFor(mc -> !ClientHiveState.isVisitorTutorialToastsEnabled());
                    serverCtx.runOnServer(server -> {
                        if (HiveMindConfig.isVisitorTutorialToastsEnabled()) {
                            throw new AssertionError("OP must be able to update server visitorTutorialToasts via C2S payload");
                        }
                        var sp = server.getPlayerList().getPlayer(playerUuid);
                        if (sp != null) {
                            server.getPlayerList().deop(sp.nameAndId());
                        }
                    });

                    context.runOnClient(mc -> ClientHiveActions.leaveHive());
                    reconnect.waitForServerboundPackets();
                    reconnect.waitForClientboundPackets();
                    context.waitFor(mc -> !ClientHiveState.isInHive() && ClientBondState.isSynced());
                    context.runOnClient(mc -> ClientHiveActions.joinHive(HiveMindData.DEFAULT_HIVE_ID, ""));
                    reconnect.waitForServerboundPackets();
                    reconnect.waitForClientboundPackets();
                    context.waitFor(mc ->
                        ClientHiveState.isWorldDefault() && ClientBondState.getEffectsPercent() == 100
                    );

                    // 5. Real dedicated-server peer integration: live HUD feeds, underwater sync, mob & tool-break audio, and Shared Storage UI
                    List<Identifier> receivedSounds = new CopyOnWriteArrayList<>();
                    SoundEventListener soundListener = (SoundInstance sound, WeighedSoundEvents accessor, float range) ->
                        receivedSounds.add(sound.getIdentifier());
                    context.runOnClient(mc -> {
                        mc.gui.setScreen(null);
                        ClientHudFeedState.reset();
                        mc.getSoundManager().addListener(soundListener);
                    });

                    BlockPos peerBase = new BlockPos(200, 80, 200);
                    BlockPos waterFeet = peerBase;
                    BlockPos waterEye = peerBase.above();
                    BlockPos chestPos = peerBase.offset(2, 0, 0);
                    ServerPlayer[] peerRef = new ServerPlayer[1];
                    Zombie[] zombieRef = new Zombie[1];
                    try {
                        serverCtx.runOnServer(server -> {
                            ServerLevel level = server.overworld();
                            ServerPlayer realClient = server.getPlayerList().getPlayer(playerUuid);
                            if (realClient != null) {
                                realClient.setGameMode(GameType.SURVIVAL);
                                realClient.teleportTo(0.5, 80.0, 0.5);
                            }
                            ServerPlayer peer = HiveMindTestSupport.spawnTestPlayerWithChannel(server, level, "PeerAlly").player();
                            peerRef[0] = peer;
                            peer.setGameMode(GameType.SURVIVAL);
                            peer.teleportTo(peerBase.getX() + 0.5, peerBase.getY(), peerBase.getZ() + 0.5);

                            // 5a. Damage & Food feeds over real dedicated-server network
                            peer.setHealth(20.0F);
                            peer.hurtServer(level, level.damageSources().fall(), 4.0F);
                            peer.getFoodData().setFoodLevel(14);
                            peer.getFoodData().setSaturation(0.0F);
                            ItemStack beef = new ItemStack(Items.COOKED_BEEF, 2);
                            var consumable = beef.get(DataComponents.CONSUMABLE);
                            if (consumable != null) {
                                consumable.onConsume(level, peer, beef);
                            }
                        });
                        reconnect.waitForClientboundPackets();
                        context.waitFor(mc -> {
                            boolean hasDamage = ClientHudFeedState.snapshotDamageEntries(true).stream()
                                .anyMatch(e -> "PeerAlly".equals(e.playerName()) && e.iconType() == DamageIconType.FALL);
                            boolean hasFood = ClientHudFeedState.snapshotRightEntries(true).stream()
                                .anyMatch(e -> e instanceof ClientHudFeedState.FoodEntry fe
                                    && "PeerAlly".equals(fe.playerName())
                                    && fe.recoveredFoodPoints() == 6);
                            return hasDamage && hasFood;
                        });

                        // 5b. Remote teammate underwater sync activates client shared underwater state
                        serverCtx.runOnServer(server -> {
                            ServerLevel level = server.overworld();
                            ServerPlayer peer = peerRef[0];
                            level.setBlock(waterFeet, Blocks.WATER.defaultBlockState(), 3);
                            level.setBlock(waterEye, Blocks.WATER.defaultBlockState(), 3);
                            peer.teleportTo(waterFeet.getX() + 0.5, waterFeet.getY(), waterFeet.getZ() + 0.5);
                            peer.baseTick();
                            HiveMindManager.onEndServerTick(server);
                        });
                        reconnect.waitForClientboundPackets();
                        context.waitFor(mc -> ClientBondState.isHiveUnderwater() && ClientUnderwaterState.shouldApplySharedUnderwater(mc.player));

                        serverCtx.runOnServer(server -> {
                            ServerLevel level = server.overworld();
                            ServerPlayer peer = peerRef[0];
                            level.setBlock(waterFeet, Blocks.AIR.defaultBlockState(), 3);
                            level.setBlock(waterEye, Blocks.AIR.defaultBlockState(), 3);
                            peer.baseTick();
                            HiveMindManager.onEndServerTick(server);
                        });
                        reconnect.waitForClientboundPackets();
                        context.waitFor(mc -> !ClientBondState.isHiveUnderwater() && !ClientUnderwaterState.shouldApplySharedUnderwater(mc.player));

                        // 5c. Remote mob sound & tool-break sound reach client SoundManager from 200+ blocks away
                        serverCtx.runOnServer(server -> {
                            ServerLevel level = server.overworld();
                            ServerPlayer peer = peerRef[0];
                            Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
                            if (zombie == null) {
                                throw new AssertionError("Failed to spawn Zombie on dedicated server");
                            }
                            zombieRef[0] = zombie;
                            zombie.setPos(peerBase.getX() + 3.0, peerBase.getY(), peerBase.getZ() + 0.5);
                            level.addFreshEntity(zombie);
                            for (int i = 0; i < 35; i++) {
                                zombie.playAmbientSound();
                            }

                            ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
                            pick.setDamageValue(pick.getMaxDamage() - 1);
                            peer.getInventory().setSelectedSlot(0);
                            peer.getInventory().setItem(0, pick);
                            pick.hurtAndBreak(1, peer, EquipmentSlot.MAINHAND);
                        });
                        reconnect.waitForClientboundPackets();
                        context.waitFor(mc ->
                            receivedSounds.contains(SoundEvents.ZOMBIE_AMBIENT.location())
                                && receivedSounds.contains(SoundEvents.ITEM_BREAK.value().location())
                        );

                        // 5d. Remote Shared Storage UI opens ContainerScreen with opener banner on real client
                        serverCtx.runOnServer(server -> {
                            ServerLevel level = server.overworld();
                            ServerPlayer peer = peerRef[0];
                            HiveMindConfig.setSharedStorage(true);
                            HiveMindManager.onConfigChanged(server);
                            level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                            var hit = new BlockHitResult(Vec3.atCenterOf(chestPos), Direction.UP, chestPos, false);
                            level.getBlockState(chestPos).useWithoutItem(level, peer, hit);
                        });
                        reconnect.waitForClientboundPackets();
                        context.waitFor(mc ->
                            mc.gui.screen() instanceof ContainerScreen
                                && "PeerAlly".equals(ClientSharedStorageState.getOpenerNameForMenu(mc.player.containerMenu))
                        );
                        context.runOnClient(mc -> mc.player.closeContainer());
                        reconnect.waitForServerboundPackets();

                        // 5e. Real dedicated-server non-OP Solo client clicking a listed Hive in HiveMindGroupListScreen
                        ServerPlayer[] pwdHostRef = new ServerPlayer[1];
                        String openHiveId = HiveMindData.TEAM_HIVE_PREFIX + "grupo_de_pessoas_legais";
                        String pwdHiveId = HiveMindData.TEAM_HIVE_PREFIX + "Teste_pwd";
                        try {
                            serverCtx.runOnServer(server -> {
                                ServerLevel level = server.overworld();
                                ServerPlayer realClient = server.getPlayerList().getPlayer(playerUuid);
                                if (realClient != null) {
                                    HiveMindManager.handleHiveAction(
                                        realClient,
                                        new net.iakee.hivemind.network.HiveMindHiveActionPayload(
                                            net.iakee.hivemind.network.HiveMindHiveActionPayload.Action.LEAVE,
                                            null,
                                            ""
                                        )
                                    );
                                }
                                HiveMindManager.handleCreateHive(peerRef[0], "grupo de pessoas legais", HivePrivacyMode.OPEN, "");
                                ServerPlayer pwdHost = HiveMindTestSupport.spawnTestPlayerWithChannel(server, level, "PwdHost").player();
                                pwdHostRef[0] = pwdHost;
                                HiveMindManager.handleCreateHive(pwdHost, "Teste pwd", HivePrivacyMode.PASSWORD, "secret123");
                            });
                            reconnect.waitForClientboundPackets();
                            context.waitFor(mc ->
                                ClientHiveState.isSynced()
                                    && !ClientHiveState.isInHive()
                                    && ClientHiveState.getHiveSummary(openHiveId) != null
                                    && ClientHiveState.getHiveSummary(pwdHiveId) != null
                            );
                            context.runOnClient(mc -> mc.gui.setScreen(new HiveMindGroupListScreen(null)));
                            context.waitForScreen(HiveMindGroupListScreen.class);

                            double[] clickPos = new double[2];
                            context.runOnClient(mc -> {
                                HiveMindGroupListScreen screen = (HiveMindGroupListScreen) mc.gui.screen();
                                ContainerObjectSelectionList<?> browserList = null;
                                for (var child : screen.children()) {
                                    if (child instanceof ContainerObjectSelectionList<?> list) {
                                        browserList = list;
                                        break;
                                    }
                                }
                                if (browserList == null || browserList.children().size() < 3) {
                                    throw new AssertionError("Expected at least 3 rows in BrowserList on dedicated server");
                                }
                                // Locate row matching openHiveId (no pending invites so BrowserList order matches ClientHiveState.getHives())
                                int openIndex = -1;
                                List<net.iakee.hivemind.network.HiveMindStateSyncPayload.HiveSummary> hives = ClientHiveState.getHives();
                                for (int i = 0; i < hives.size(); i++) {
                                    if (openHiveId.equals(hives.get(i).hiveId())) {
                                        openIndex = i;
                                        break;
                                    }
                                }
                                if (openIndex < 0 || openIndex >= browserList.children().size()) {
                                    throw new AssertionError("Could not locate 'grupo de pessoas legais' row in BrowserList");
                                }
                                var openRow = browserList.children().get(openIndex);
                                double guiX = openRow.getX() + openRow.getWidth() / 2.0D;
                                double guiY = openRow.getY() + openRow.getHeight() / 2.0D;
                                double scaleX = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
                                double scaleY = (double) mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight();
                                clickPos[0] = guiX * scaleX;
                                clickPos[1] = guiY * scaleY;
                            });
                            context.getInput().setCursorPos(clickPos[0], clickPos[1]);
                            context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                            context.waitTicks(1);
                            context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                            context.waitTicks(2);
                            context.runOnClient(mc -> {
                                HiveMindGroupListScreen screen = (HiveMindGroupListScreen) mc.gui.screen();
                                String joinNowLabel = Component.translatable("hivemind.gui.join_now").getString();
                                boolean hasJoinNow = screen.children().stream()
                                    .anyMatch(w -> w instanceof Button b && joinNowLabel.equals(b.getMessage().getString()));
                                if (!hasJoinNow) {
                                    throw new AssertionError("Clicking 'grupo de pessoas legais' row on multiplayer client must show Join Now");
                                }
                                ContainerObjectSelectionList<?> browserList = null;
                                ContainerObjectSelectionList<?> inspList = null;
                                for (var child : screen.children()) {
                                    if (child instanceof ContainerObjectSelectionList<?> list) {
                                        if (browserList == null) browserList = list;
                                        else inspList = list;
                                    }
                                }
                                boolean hasMember = inspList != null && inspList.children().stream()
                                    .anyMatch(e -> e.getClass().getSimpleName().contains("InspectorMemberEntry"));
                                if (!hasMember) {
                                    throw new AssertionError("Clicking 'grupo de pessoas legais' row must display its member in inspector");
                                }
                            });
                            // Second click on selected OPEN row triggers join over dedicated-server network
                            context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                            context.waitTicks(1);
                            context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                            reconnect.waitForServerboundPackets();
                            reconnect.waitForClientboundPackets();
                            context.waitFor(mc -> openHiveId.equals(ClientHiveState.getCurrentHiveId()));

                            // Leave back to Solo and verify PASSWORD hive request-join flow
                            context.runOnClient(mc -> {
                                ClientHiveActions.leaveHive();
                                mc.gui.setScreen(null);
                            });
                            reconnect.waitForServerboundPackets();
                            reconnect.waitForClientboundPackets();
                            context.waitFor(mc -> ClientHiveState.isSynced() && !ClientHiveState.isInHive());
                            context.runOnClient(mc -> mc.gui.setScreen(new HiveMindGroupListScreen(null)));
                            context.waitForScreen(HiveMindGroupListScreen.class);
                            context.runOnClient(mc -> {
                                HiveMindGroupListScreen screen = (HiveMindGroupListScreen) mc.gui.screen();
                                ContainerObjectSelectionList<?> browserList = (ContainerObjectSelectionList<?>) screen.children().stream()
                                    .filter(ContainerObjectSelectionList.class::isInstance)
                                    .findFirst()
                                    .orElseThrow();
                                int pwdIndex = -1;
                                List<net.iakee.hivemind.network.HiveMindStateSyncPayload.HiveSummary> hives = ClientHiveState.getHives();
                                for (int i = 0; i < hives.size(); i++) {
                                    if (pwdHiveId.equals(hives.get(i).hiveId())) {
                                        pwdIndex = i;
                                        break;
                                    }
                                }
                                if (pwdIndex < 0 || pwdIndex >= browserList.children().size()) {
                                    throw new AssertionError("Could not locate 'Teste pwd' row in BrowserList");
                                }
                                var pwdRow = browserList.children().get(pwdIndex);
                                double guiX = pwdRow.getX() + pwdRow.getWidth() / 2.0D;
                                double guiY = pwdRow.getY() + pwdRow.getHeight() / 2.0D;
                                double scaleX = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
                                double scaleY = (double) mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight();
                                clickPos[0] = guiX * scaleX;
                                clickPos[1] = guiY * scaleY;
                            });
                            context.getInput().setCursorPos(clickPos[0], clickPos[1]);
                            context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                            context.waitTicks(1);
                            context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                            context.waitTicks(2);
                            context.runOnClient(mc -> {
                                HiveMindGroupListScreen screen = (HiveMindGroupListScreen) mc.gui.screen();
                                String reqShortLabel = Component.translatable("hivemind.gui.request_short").getString();
                                Button reqBtn = screen.children().stream()
                                    .filter(w -> w instanceof Button b && reqShortLabel.equals(b.getMessage().getString()))
                                    .map(Button.class::cast)
                                    .findFirst()
                                    .orElseThrow(() -> new AssertionError("Expected Request Join button for PASSWORD hive"));
                                reqBtn.onPress(new net.minecraft.client.input.KeyEvent(0, 0, 0));
                            });
                            reconnect.waitForServerboundPackets();
                            reconnect.waitForClientboundPackets();
                            context.waitFor(mc -> ClientHiveState.hasOutgoingJoinRequest(pwdHiveId));
                        } finally {
                            serverCtx.runOnServer(server -> {
                                if (pwdHostRef[0] != null) {
                                    HiveMindTestSupport.cleanupPlayers(server, pwdHostRef[0]);
                                }
                                ServerPlayer realClient = server.getPlayerList().getPlayer(playerUuid);
                                if (realClient != null) {
                                    HiveMindManager.handleJoinHive(realClient, HiveMindData.DEFAULT_HIVE_ID, "");
                                }
                            });
                            reconnect.waitForClientboundPackets();
                            context.runOnClient(mc -> mc.gui.setScreen(null));
                        }
                    } finally {
                        context.runOnClient(mc -> mc.getSoundManager().removeListener(soundListener));
                        serverCtx.runOnServer(server -> {
                            ServerLevel level = server.overworld();
                            if (zombieRef[0] != null) {
                                zombieRef[0].discard();
                            }
                            if (peerRef[0] != null) {
                                peerRef[0].closeContainer();
                                HiveMindTestSupport.cleanupPlayers(server, peerRef[0]);
                            }
                            level.setBlock(waterFeet, Blocks.AIR.defaultBlockState(), 3);
                            level.setBlock(waterEye, Blocks.AIR.defaultBlockState(), 3);
                            level.setBlock(chestPos, Blocks.AIR.defaultBlockState(), 3);
                            HiveMindConfig.setSharedStorage(false);
                            HiveMindManager.onConfigChanged(server);
                        });
                    }

                    // 6. BL-021.23 / TD-013: Unsynced multiplayer session keeps settings screen read-only and blocks Hives/My Hive tabs
                    context.runOnClient(mc -> {
                        ClientHiveState.reset();
                        mc.gui.setScreen(new HiveMindSettingsHubScreen(null));
                    });
                    context.waitForScreen(HiveMindSettingsHubScreen.class);
                    context.runOnClient(mc -> {
                        HiveMindHubScreen unsyncedScreen = (HiveMindHubScreen) mc.gui.screen();
                        List<AbstractWidget> generalWidgets = collectOptionWidgets(unsyncedScreen);
                        String unsyncedNotice = Component.translatable("hivemind.settings.server_unsynced_notice").getString();
                        boolean hasUnsyncedNotice = generalWidgets.stream()
                            .anyMatch(w -> unsyncedNotice.equals(w.getMessage().getString()));
                        if (!hasUnsyncedNotice) {
                            throw new AssertionError("Expected server_unsynced_notice banner in unsynced multiplayer screen");
                        }
                        if (isFooterButtonActive(unsyncedScreen, "hivemind.settings.reset")) {
                            throw new AssertionError("Unsynced multiplayer settings screen must disable Reset Defaults");
                        }
                        String sharingLabel = Component.translatable("hivemind.settings.page.sharing").getString();
                        unsyncedScreen.children().stream()
                            .filter(w -> w instanceof Button b && sharingLabel.equals(b.getMessage().getString()))
                            .map(Button.class::cast)
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Expected Inventory & XP radio tab"))
                            .onPress(new net.minecraft.client.input.KeyEvent(0, 0, 0));
                        List<AbstractWidget> widgets = collectOptionWidgets(unsyncedScreen);
                        assertWidgetInactive(widgets, "hivemind.settings.sync_hotbar");
                        String hivesLabel = Component.translatable("hivemind.gui.tab.hives").getString();
                        Button hivesTab = unsyncedScreen.children().stream()
                            .filter(w -> w instanceof Button b && hivesLabel.equals(b.getMessage().getString()))
                            .map(Button.class::cast)
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Expected Hives tab in unsynced multiplayer screen"));
                        if (hivesTab.active) {
                            throw new AssertionError("Hives tab must stay disabled when multiplayer server is unsynced");
                        }
                        mc.gui.setScreen(null);
                    });
                }

                // 7. Disconnect cleanup: all client caches must reset cleanly after closing dedicated server connection
                context.waitTicks(2);
                context.runOnClient(mc -> {
                    if (ClientBondState.isSynced()
                        || ClientHiveState.isSynced()
                        || !ClientHudFeedState.snapshotDamageEntries(true).isEmpty()
                        || !ClientHudFeedState.snapshotRightEntries(true).isEmpty()
                        || ClientSharedStorageState.getContainerId() != -1
                        || ClientUnderwaterState.shouldApplySharedUnderwater(mc.player)) {
                        throw new AssertionError("All client caches must reset cleanly on server disconnect");
                    }
                });

                // 8. BL-022.10: Mismatched protocol version must disconnect cleanly during configuration
                String serverAddress = "localhost:" + serverPort;
                HiveMindClient.setHandshakeResponseOverrideForTests(new HiveMindHandshakePayload(999, "9.9.9-test"));
                try {
                    connectExpectingDisconnect(context, serverAddress, "Hive Mind protocol mismatch", "protocol 999");
                } finally {
                    HiveMindClient.setHandshakeResponseOverrideForTests(null);
                }

                // 9. BL-022.10: Client without Hive Mind handshake channel must disconnect with clear requirement
                ClientConfigurationNetworking.unregisterGlobalReceiver(HiveMindHandshakePayload.TYPE);
                try {
                    connectExpectingDisconnect(
                        context,
                        serverAddress,
                        "This server requires Hive Mind",
                        HiveMindHandshakePayload.currentModVersion()
                    );
                } finally {
                    HiveMindClient.registerHandshakeReceiver();
                }
            }
        } finally {
            try {
                if (hadConfig && previousConfig != null) {
                    Files.createDirectories(configPath.getParent());
                    Files.write(configPath, previousConfig);
                    HiveMindConfig.load();
                } else {
                    Files.deleteIfExists(configPath);
                    Files.deleteIfExists(HiveMindConfig.getBackupPath(configPath));
                    HiveMindConfig.resetLoadedStateForTests();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void connectExpectingDisconnect(
        ClientGameTestContext context,
        String address,
        String expectedToken1,
        String expectedToken2
    ) {
        context.runOnClient(mc -> {
            TitleScreen title = new TitleScreen();
            mc.gui.setScreen(title);
            ServerData serverData = new ServerData("localhost", address, ServerData.Type.OTHER);
            ConnectScreen.startConnecting(title, mc, ServerAddress.parseString(address), serverData, false, null);
        });
        context.waitForScreen(DisconnectedScreen.class);
        context.runOnClient(mc -> {
            String reason = mc.gui.screen().getNarrationMessage().getString();
            if (!reason.contains(expectedToken1) || !reason.contains(expectedToken2)) {
                throw new AssertionError(
                    "Expected disconnect screen containing [" + expectedToken1 + "] and [" + expectedToken2
                        + "], got: " + reason
                );
            }
            mc.gui.setScreen(new TitleScreen());
        });
    }

    private static List<AbstractWidget> collectOptionWidgets(HiveMindHubScreen screen) {
        ContainerObjectSelectionList<?> list = null;
        for (var child : screen.children()) {
            if (child instanceof ContainerObjectSelectionList<?> ol) {
                list = ol;
                break;
            }
        }
        if (list == null) {
            throw new AssertionError("Settings list not found");
        }
        List<AbstractWidget> widgets = new ArrayList<>();
        for (Object obj : list.children()) {
            if (obj instanceof ContainerEventHandler entry) {
                for (var child : entry.children()) {
                    if (child instanceof AbstractWidget widget) {
                        widgets.add(widget);
                    }
                }
            }
        }
        return widgets;
    }

    private static AbstractWidget findWidgetWithPrefix(List<AbstractWidget> widgets, String translationKey, Object... args) {
        String label = Component.translatable(translationKey, args).getString();
        String prefix = label.contains(":") ? label.substring(0, label.indexOf(':')) : label;
        for (AbstractWidget widget : widgets) {
            if (widget.getMessage().getString().startsWith(prefix)) {
                return widget;
            }
        }
        throw new AssertionError("Expected widget for key " + translationKey);
    }

    private static void assertWidgetActive(List<AbstractWidget> widgets, String translationKey, Object... args) {
        if (!findWidgetWithPrefix(widgets, translationKey, args).active) {
            throw new AssertionError("Expected active widget for key " + translationKey);
        }
    }

    private static void assertWidgetInactive(List<AbstractWidget> widgets, String translationKey, Object... args) {
        if (findWidgetWithPrefix(widgets, translationKey, args).active) {
            throw new AssertionError("Expected inactive widget for key " + translationKey);
        }
    }

    private static boolean hasFooterButton(Screen screen, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && label.equals(button.getMessage().getString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFooterButtonActive(Screen screen, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && label.equals(button.getMessage().getString())) {
                return button.active;
            }
        }
        return false;
    }
}
