package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientSharedStorageState;
import net.iakee.hivemind.client.ClientUnderwaterState;
import net.iakee.hivemind.client.HiveMindSettingsScreen;
import net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen;
import net.iakee.hivemind.client.gui.HiveMindGroupListScreen;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.network.DamageIconType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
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
            try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
                serverProperties.setProperty("server-port", Integer.toString(socket.getLocalPort()));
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

                    // Open Settings UI as non-OP in "world": Manage Hives & Ko-fi visible, sharing rules hidden.
                    context.setScreen(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        return new HiveMindSettingsScreen(mc.gui.screen(), mc.options);
                    });
                    context.waitForScreen(HiveMindSettingsScreen.class);
                    context.runOnClient(mc -> {
                        HiveMindSettingsScreen screen = (HiveMindSettingsScreen) mc.gui.screen();
                        List<AbstractWidget> optionWidgets = collectOptionWidgets(screen);
                        assertHasWidgetWithPrefix(optionWidgets, "hivemind.settings.manage_hives");
                        assertHasWidgetWithPrefix(optionWidgets, "hivemind.settings.kofi");
                        assertMissingWidgetWithPrefix(optionWidgets, "hivemind.settings.sync_hotbar");
                        assertMissingWidgetWithPrefix(optionWidgets, "hivemind.settings.affinity.ui", 100, "");
                        if (hasFooterButton(screen, "hivemind.settings.reset")) {
                            throw new AssertionError("Reset Defaults must be hidden for non-leader/non-OP player");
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

                    // Open Active Group screen & Settings screen as Hive Leader -> sharing controls visible!
                    context.setScreen(() -> new HiveMindActiveGroupScreen(null));
                    context.waitForScreen(HiveMindActiveGroupScreen.class);

                    context.setScreen(() -> {
                        Minecraft mc = Minecraft.getInstance();
                        return new HiveMindSettingsScreen(mc.gui.screen(), mc.options);
                    });
                    context.waitForScreen(HiveMindSettingsScreen.class);
                    context.runOnClient(mc -> {
                        HiveMindSettingsScreen screen = (HiveMindSettingsScreen) mc.gui.screen();
                        List<AbstractWidget> optionWidgets = collectOptionWidgets(screen);
                        assertHasWidgetWithPrefix(optionWidgets, "hivemind.settings.sync_hotbar");
                        assertHasWidgetWithPrefix(optionWidgets, "hivemind.settings.kofi");
                        if (!hasFooterButton(screen, "hivemind.settings.reset")) {
                            throw new AssertionError("Hive Leader must see Reset Defaults in Hive Settings");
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

                    // 6. BL-021.23 / TD-013: Unsynced multiplayer session keeps settings screen read-only and blocks Manage Hives
                    context.runOnClient(mc -> {
                        ClientHiveState.reset();
                        mc.gui.setScreen(new HiveMindSettingsScreen(null, mc.options));
                    });
                    context.waitForScreen(HiveMindSettingsScreen.class);
                    context.runOnClient(mc -> {
                        HiveMindSettingsScreen unsyncedScreen = (HiveMindSettingsScreen) mc.gui.screen();
                        List<AbstractWidget> widgets = collectOptionWidgets(unsyncedScreen);
                        assertMissingWidgetWithPrefix(widgets, "hivemind.settings.sync_hotbar");
                        if (hasFooterButton(unsyncedScreen, "hivemind.settings.reset")) {
                            throw new AssertionError("Unsynced multiplayer settings screen must hide Reset Defaults");
                        }
                        String manageLabel = Component.translatable("hivemind.settings.manage_hives").getString();
                        Button manageBtn = widgets.stream()
                            .filter(w -> w instanceof Button b && manageLabel.equals(b.getMessage().getString()))
                            .map(Button.class::cast)
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Expected Manage Hives button in unsynced multiplayer screen"));
                        if (manageBtn.active) {
                            throw new AssertionError("Manage Hives button must stay disabled when multiplayer server is unsynced");
                        }
                        String unsyncedNotice = Component.translatable("hivemind.settings.server_unsynced_notice").getString();
                        boolean hasUnsyncedNotice = widgets.stream()
                            .anyMatch(w -> w instanceof MultiLineTextWidget && unsyncedNotice.equals(w.getMessage().getString()));
                        if (!hasUnsyncedNotice) {
                            throw new AssertionError("Expected server_unsynced_notice banner in unsynced multiplayer screen");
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

    private static List<AbstractWidget> collectOptionWidgets(HiveMindSettingsScreen screen) {
        OptionsList list = null;
        for (var child : screen.children()) {
            if (child instanceof OptionsList ol) {
                list = ol;
                break;
            }
        }
        if (list == null) {
            throw new AssertionError("OptionsList not found");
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

    private static boolean hasWidgetWithPrefix(List<AbstractWidget> widgets, String translationKey, Object... args) {
        String label = Component.translatable(translationKey, args).getString();
        String prefix = label.contains(":") ? label.substring(0, label.indexOf(':')) : label;
        for (AbstractWidget widget : widgets) {
            if (widget.getMessage().getString().startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static void assertHasWidgetWithPrefix(List<AbstractWidget> widgets, String translationKey, Object... args) {
        if (!hasWidgetWithPrefix(widgets, translationKey, args)) {
            throw new AssertionError("Expected widget for key " + translationKey);
        }
    }

    private static void assertMissingWidgetWithPrefix(List<AbstractWidget> widgets, String translationKey, Object... args) {
        if (hasWidgetWithPrefix(widgets, translationKey, args)) {
            throw new AssertionError("Did NOT expect widget for key " + translationKey);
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
}
