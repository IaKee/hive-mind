package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.HiveMindSettingsScreen;
import net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen;
import net.iakee.hivemind.client.gui.HiveMindGroupListScreen;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

            try (TestDedicatedServerContext serverCtx = context.worldBuilder().createServer()) {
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
