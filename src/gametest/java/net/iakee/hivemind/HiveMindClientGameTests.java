package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientOnboardingToastController;
import net.iakee.hivemind.client.ClientUnderwaterState;
import net.iakee.hivemind.client.HiveMindOnboardingToast;
import net.iakee.hivemind.client.HiveMindSettingsScreen;
import net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen;
import net.iakee.hivemind.client.gui.HiveMindCreateHiveScreen;
import net.iakee.hivemind.client.gui.HiveMindGroupListScreen;
import net.iakee.hivemind.client.gui.HiveMindInventorySlotsScreen;
import net.iakee.hivemind.client.gui.HiveMindManageHiveScreen;
import net.iakee.hivemind.client.gui.PasswordEditBox;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationThunk;
import net.minecraft.client.gui.narration.NarrationTrigger;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Client smoke and widget-coupling tests for the settings screen at the smallest
 * resolution covered by the manual test matrix.
 */
public final class HiveMindClientGameTests implements FabricClientGameTest {
    private static final int TEST_WIDTH = 640;
    private static final int TEST_HEIGHT = 360;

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
            throw new AssertionError("Failed to snapshot config before client gametest", e);
        }

        try {
            HiveMindConfig.resetToDefaults();
            context.getInput().resizeWindow(TEST_WIDTH, TEST_HEIGHT);

            // 0. Verify OptionsScreen integration exposes "Hive Mind..." and opens HiveMindSettingsScreen
            context.setScreen(() -> {
                Minecraft minecraft = Minecraft.getInstance();
                return new OptionsScreen(new TitleScreen(), minecraft.options);
            });
            context.waitForScreen(OptionsScreen.class);
            context.runOnClient(minecraft -> {
                Button modOptionsBtn = findButtonByText(minecraft.gui.screen(), "hivemind.options.button");
                if (!modOptionsBtn.active) {
                    throw new AssertionError("Hive Mind options button in OptionsScreen must be active");
                }
                modOptionsBtn.onPress(new KeyEvent(0, 0, 0));
            });
            context.waitForScreen(HiveMindSettingsScreen.class);

            context.runOnClient(minecraft -> {
                Screen current = minecraft.gui.screen();
                if (!(current instanceof HiveMindSettingsScreen settingsScreen)) {
                    throw new AssertionError("Hive Mind settings screen did not open");
                }
                if (current.width != TEST_WIDTH || current.height != TEST_HEIGHT) {
                    throw new AssertionError(
                        "Unexpected settings screen size: " + current.width + "x" + current.height
                    );
                }
                if (current.getTitle().getString().isBlank()) {
                    throw new AssertionError("Settings screen must expose a non-empty title for narration");
                }
                for (var child : current.children()) {
                    if (child instanceof AbstractWidget widget) {
                        assertWidgetInViewport(widget, current.width, current.height);
                    }
                }

                List<AbstractWidget> optionWidgets = collectOptionWidgets(settingsScreen);
                if (optionWidgets.isEmpty()) {
                    throw new AssertionError("Expected option widgets inside HiveMindSettingsScreen OptionsList");
                }

                // 1. Verify Sync Hotbar <-> Main Hand coupling & Offhand default OFF
                CycleButton<?> syncHotbarBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.sync_hotbar");
                CycleButton<?> mainHandBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.sync_main_hand");
                CycleButton<?> offHandBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.sync_off_hand");
                if (!mainHandBtn.active || HiveMindConfig.isSyncMainHandEnabled()) {
                    throw new AssertionError("Main Hand button must start active and OFF when Sync Hotbar is ON");
                }
                if (HiveMindConfig.isSyncOffHandEnabled()) {
                    throw new AssertionError("Offhand sync must default to OFF");
                }
                pressButton(mainHandBtn);
                if (!HiveMindConfig.isSyncMainHandEnabled()) {
                    throw new AssertionError("Toggling Main Hand ON while Sync Hotbar is ON must update config");
                }
                pressButton(syncHotbarBtn);
                if (mainHandBtn.active || HiveMindConfig.isSyncHotbarEnabled() || HiveMindConfig.isMainHandSynced()) {
                    throw new AssertionError("Toggling Sync Hotbar OFF must disable Main Hand button and effective main-hand sync");
                }
                pressButton(syncHotbarBtn);
                if (!mainHandBtn.active || !HiveMindConfig.isSyncHotbarEnabled() || !HiveMindConfig.isMainHandSynced()) {
                    throw new AssertionError("Toggling Sync Hotbar back ON must re-enable Main Hand button and preserve main-hand preference");
                }
                pressButton(mainHandBtn);
                if (HiveMindConfig.isSyncMainHandEnabled()) {
                    throw new AssertionError("Toggling Main Hand back OFF must update config");
                }
                pressButton(offHandBtn);
                if (!HiveMindConfig.isSyncOffHandEnabled()) {
                    throw new AssertionError("Toggling Offhand ON must update config");
                }
                pressButton(offHandBtn);
                if (HiveMindConfig.isSyncOffHandEnabled()) {
                    throw new AssertionError("Toggling Offhand back OFF must restore config");
                }

                // 2. Verify Ignore Creative on Death <-> Wipe Inv (Creative) coupling
                CycleButton<?> excludeCreativeBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.exclude_creative");
                CycleButton<?> wipeCreativeBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.wipe_creative");
                if (!wipeCreativeBtn.active) {
                    throw new AssertionError("Wipe Inv (Creative) must start active when Ignore Creative is ON");
                }
                pressButton(excludeCreativeBtn);
                if (wipeCreativeBtn.active) {
                    throw new AssertionError("Disabling Ignore Creative on Death must deactivate Wipe Inv (Creative)");
                }
                pressButton(excludeCreativeBtn);
                if (!wipeCreativeBtn.active) {
                    throw new AssertionError("Re-enabling Ignore Creative on Death must reactivate Wipe Inv (Creative)");
                }

                // 3. Verify Shared Mob Sounds <-> Filter & Volume slider coupling
                CycleButton<?> sharedMobSoundsBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.shared_mob_sounds");
                CycleButton<?> mobSoundFilterBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.shared_mob_sound_filter");
                AbstractWidget volumeSlider = findWidgetByPrefix(optionWidgets, "hivemind.settings.shared_mob_sound_volume", 100);
                if (!mobSoundFilterBtn.active || !volumeSlider.active) {
                    throw new AssertionError("Mob sound filter and volume slider must start active");
                }
                pressButton(sharedMobSoundsBtn);
                if (mobSoundFilterBtn.active || volumeSlider.active) {
                    throw new AssertionError("Disabling Shared Mob Sounds must deactivate filter and volume slider");
                }
                pressButton(sharedMobSoundsBtn);
                if (!mobSoundFilterBtn.active || !volumeSlider.active) {
                    throw new AssertionError("Re-enabling Shared Mob Sounds must reactivate filter and volume slider");
                }

                // 3b. Verify Shared Cave Sounds toggle updates config
                CycleButton<?> sharedCaveSoundsBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.shared_cave_sounds");
                if (!HiveMindConfig.isSharedCaveSoundsEnabled()) {
                    throw new AssertionError("Shared Cave Sounds must default to ON");
                }
                pressButton(sharedCaveSoundsBtn);
                if (HiveMindConfig.isSharedCaveSoundsEnabled()) {
                    throw new AssertionError("Disabling Shared Cave Sounds must update config");
                }
                pressButton(sharedCaveSoundsBtn);
                if (!HiveMindConfig.isSharedCaveSoundsEnabled()) {
                    throw new AssertionError("Re-enabling Shared Cave Sounds must restore config");
                }

                // 3c. Verify Sync Advancements toggle defaults ON and updates config
                CycleButton<?> syncAdvancementsBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.sync_advancements");
                if (!HiveMindConfig.isSyncAdvancementsEnabled()) {
                    throw new AssertionError("Sync Advancements must default to ON");
                }
                pressButton(syncAdvancementsBtn);
                if (HiveMindConfig.isSyncAdvancementsEnabled()) {
                    throw new AssertionError("Disabling Sync Advancements must update config");
                }
                pressButton(syncAdvancementsBtn);
                if (!HiveMindConfig.isSyncAdvancementsEnabled()) {
                    throw new AssertionError("Re-enabling Sync Advancements must restore config");
                }

                // 3c-2. Verify Shared Storage UI toggle defaults OFF and updates config
                CycleButton<?> sharedStorageBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.shared_storage");
                if (HiveMindConfig.isSharedStorageEnabled()) {
                    throw new AssertionError("Shared Storage UI must default to OFF");
                }
                pressButton(sharedStorageBtn);
                if (!HiveMindConfig.isSharedStorageEnabled()) {
                    throw new AssertionError("Enabling Shared Storage UI must update config");
                }
                pressButton(sharedStorageBtn);
                if (HiveMindConfig.isSharedStorageEnabled()) {
                    throw new AssertionError("Disabling Shared Storage UI must restore config");
                }

                // 3d. Verify Visitor Guide Toasts toggle and ensure no button labels clip their width
                CycleButton<?> visitorToastsBtn = findCycleButtonByPrefix(optionWidgets, "hivemind.settings.visitor_toasts");
                if (!HiveMindConfig.isVisitorTutorialToastsEnabled()) {
                    throw new AssertionError("Visitor Guide Toasts must default to ON");
                }
                pressButton(visitorToastsBtn);
                if (HiveMindConfig.isVisitorTutorialToastsEnabled()) {
                    throw new AssertionError("Disabling Visitor Guide Toasts must update config");
                }
                pressButton(visitorToastsBtn);
                if (!HiveMindConfig.isVisitorTutorialToastsEnabled()) {
                    throw new AssertionError("Re-enabling Visitor Guide Toasts must restore config");
                }
                for (AbstractWidget widget : optionWidgets) {
                    if (widget instanceof CycleButton<?> button) {
                        int textWidth = minecraft.font.width(button.getMessage());
                        if (textWidth > button.getWidth() - 8) {
                            throw new AssertionError("Settings button label exceeds width (" + textWidth + " > "
                                + (button.getWidth() - 8) + "): " + button.getMessage().getString());
                        }
                    }
                }

                // 3d. Verify Affinity section explicitly marks experimental status + deferred slider commit (BL-021.10)
                AbstractWidget affinityWidget = findWidgetByPrefix(
                    optionWidgets,
                    "hivemind.settings.affinity.ui",
                    100,
                    Component.translatable("hivemind.settings.affinity.linked_tag")
                );
                findWidgetByPrefix(optionWidgets, "hivemind.settings.affinity.experimental_notice");
                if (affinityWidget instanceof AbstractSliderButton affinitySlider) {
                    MouseButtonInfo leftBtn = new MouseButtonInfo(0, 0);
                    double dragX = affinitySlider.getX() + affinitySlider.getWidth() / 2.0D;
                    double dragY = affinitySlider.getY() + affinitySlider.getHeight() / 2.0D;
                    affinitySlider.onClick(new MouseButtonEvent(dragX, dragY, leftBtn), false);
                    affinitySlider.mouseDragged(new MouseButtonEvent(dragX, dragY, leftBtn), 0.0D, 0.0D);
                    if (HiveMindConfig.getAffinityPercent() != 100) {
                        throw new AssertionError("Slider must NOT persist/send updates while still dragging");
                    }
                    affinitySlider.onRelease(new MouseButtonEvent(dragX, dragY, leftBtn));
                    if (HiveMindConfig.getAffinityPercent() == 100) {
                        throw new AssertionError("Slider must apply value upon release");
                    }
                    HiveMindConfig.resetToDefaults();
                } else {
                    throw new AssertionError("Expected AbstractSliderButton for Affinity");
                }

                // 3e. Verify Manage Hives, Ko-fi Support, and Local Scope notice (TD-013) on Title Screen
                findWidgetByPrefix(optionWidgets, "hivemind.settings.local_scope_notice");
                findWidgetByPrefix(optionWidgets, "hivemind.settings.manage_hives");
                findWidgetByPrefix(optionWidgets, "hivemind.settings.kofi");

                // 4. Scroll the options list to the bottom and confirm footer Reset/Done stay inside 640x360
                OptionsList list = findOptionsList(settingsScreen);
                list.setScrollAmount(Double.MAX_VALUE);
                Button resetBtn = findFooterButton(settingsScreen, "hivemind.settings.reset");
                Button doneBtn = findFooterButton(settingsScreen, "gui.done");
                assertWidgetInViewport(resetBtn, current.width, current.height);
                assertWidgetInViewport(doneBtn, current.width, current.height);
                if (resetBtn.getX() + resetBtn.getWidth() > doneBtn.getX()) {
                    throw new AssertionError("Footer Reset and Done buttons overlap at 640x360");
                }

                // 4b. Verify Keyboard Tab / Shift+Tab navigation and Narrator output across active & coupled-disabled widgets
                assertKeyboardNavigationReachesWidgets(settingsScreen);
                assertNarrationsNonEmpty(optionWidgets, "options");
                assertNarrationsNonEmpty(List.of(resetBtn, doneBtn), "footer");

                // 4c. Mutate settings and verify Reset Defaults button restores defaults and persists across load()
                HiveMindConfig.setAffinityPercent(45);
                HiveMindConfig.setSyncHotbar(false);
                HiveMindConfig.setSyncMainHand(true);
                HiveMindConfig.setSyncOffHand(true);
                HiveMindConfig.setSharedStorage(true);
                HiveMindConfig.setVisitorTutorialToasts(false);
                minecraft.gui.setScreen(new HiveMindSettingsScreen(new TitleScreen(), minecraft.options));
                HiveMindSettingsScreen mutatedScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                findFooterButton(mutatedScreen, "hivemind.settings.reset").onPress(new KeyEvent(0, 0, 0));
                HiveMindConfig.load();
                if (HiveMindConfig.getAffinityPercent() != 100
                    || !HiveMindConfig.isSyncHotbarEnabled()
                    || HiveMindConfig.isSyncMainHandEnabled()
                    || HiveMindConfig.isSyncOffHandEnabled()
                    || HiveMindConfig.isSharedStorageEnabled()
                    || !HiveMindConfig.isVisitorTutorialToastsEnabled()) {
                    throw new AssertionError("Reset Defaults button must restore and persist default settings across load()");
                }

                // 5. Verify ClientHudFeedState & ClientUnderwaterState safe defaults on title screen
                if (ClientUnderwaterState.shouldApplySharedUnderwater(minecraft.player)
                    || ClientUnderwaterState.isUnderwaterAudioActive(minecraft.player)) {
                    throw new AssertionError("Underwater state must stay inactive when no player is in world");
                }
                ClientHudFeedState.reset();
                ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Alice", DamageIconType.MELEE, 4.0F));
                if (ClientHudFeedState.snapshotDamageEntries(true).size() != 1) {
                    throw new AssertionError("ClientHudFeedState damage entry validation failed");
                }
                ClientHudFeedState.reset();
            });

            // 5a. Resolution & GUI scale matrix on HiveMindSettingsScreen (640x360 scales 1-2; 1280x720 scales 1-4)
            assertLayoutAtResolutionAndScale(context, 640, 360, 1);
            assertLayoutAtResolutionAndScale(context, 640, 360, 2);
            assertLayoutAtResolutionAndScale(context, 1280, 720, 1);
            assertLayoutAtResolutionAndScale(context, 1280, 720, 2);
            assertLayoutAtResolutionAndScale(context, 1280, 720, 3);
            assertLayoutAtResolutionAndScale(context, 1280, 720, 4);

            // 5a-2. Visual Inventory Slot Grid: Cancel discards edits, Save persists edits, and viewport stays clean
            context.getInput().resizeWindow(TEST_WIDTH, TEST_HEIGHT);
            context.runOnClient(minecraft -> {
                minecraft.options.guiScale().set(0);
                minecraft.resizeGui();
                minecraft.gui.setScreen(new HiveMindSettingsScreen(new TitleScreen(), minecraft.options));
            });
            context.waitForScreen(HiveMindSettingsScreen.class);
            context.runOnClient(minecraft -> {
                HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                AbstractWidget slotsBtn = findWidgetByPrefix(collectOptionWidgets(settingsScreen), "hivemind.settings.configure_slots", 36);
                if (slotsBtn instanceof Button button) {
                    button.onPress(new KeyEvent(0, 0, 0));
                } else {
                    throw new AssertionError("Expected Button for hivemind.settings.configure_slots");
                }
            });
            context.waitForScreen(HiveMindInventorySlotsScreen.class);
            context.runOnClient(minecraft -> {
                HiveMindInventorySlotsScreen slotScreen = (HiveMindInventorySlotsScreen) minecraft.gui.screen();
                findButtonByText(slotScreen, "hivemind.slots.preset.main").onPress(new KeyEvent(0, 0, 0));
                if (slotScreen.getDraftSlotSync().syncedInventorySlotsMask() != HiveMindConfig.MAIN_INVENTORY_SLOT_MASK) {
                    throw new AssertionError("Main Only preset must select slots 9..35 in draft");
                }
                findButtonByText(slotScreen, "gui.cancel").onPress(new KeyEvent(0, 0, 0));
            });
            context.waitForScreen(HiveMindSettingsScreen.class);
            context.runOnClient(minecraft -> {
                if (HiveMindConfig.getSyncedInventorySlotsMask() != HiveMindConfig.ALL_INVENTORY_SLOTS_MASK) {
                    throw new AssertionError("Cancel on Inventory Slot Grid must discard draft edits");
                }
                HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                AbstractWidget slotsBtn = findWidgetByPrefix(collectOptionWidgets(settingsScreen), "hivemind.settings.configure_slots", 36);
                ((Button) slotsBtn).onPress(new KeyEvent(0, 0, 0));
            });
            context.waitForScreen(HiveMindInventorySlotsScreen.class);
            context.runOnClient(minecraft -> {
                HiveMindInventorySlotsScreen slotScreen = (HiveMindInventorySlotsScreen) minecraft.gui.screen();
                findButtonByText(slotScreen, "hivemind.slots.preset.hotbar").onPress(new KeyEvent(0, 0, 0));
                if (slotScreen.getDraftSlotSync().syncedInventorySlotsMask() != HiveMindConfig.HOTBAR_SLOT_MASK) {
                    throw new AssertionError("Hotbar Only preset must select slots 0..8 in draft");
                }
                findButtonByText(slotScreen, "hivemind.gui.save").onPress(new KeyEvent(0, 0, 0));
            });
            context.waitForScreen(HiveMindSettingsScreen.class);
            context.runOnClient(minecraft -> {
                if (HiveMindConfig.getSyncedInventorySlotsMask() != HiveMindConfig.HOTBAR_SLOT_MASK) {
                    throw new AssertionError("Save on Inventory Slot Grid must persist HOTBAR_SLOT_MASK");
                }
                HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                findWidgetByPrefix(collectOptionWidgets(settingsScreen), "hivemind.settings.configure_slots", 9);
                HiveMindConfig.resetToDefaults();
            });

            assertSlotGridLayoutAtResolutionAndScale(context, 640, 360, 1);
            assertSlotGridLayoutAtResolutionAndScale(context, 640, 360, 2);
            assertSlotGridLayoutAtResolutionAndScale(context, 1280, 720, 1);
            assertSlotGridLayoutAtResolutionAndScale(context, 1280, 720, 2);
            assertSlotGridLayoutAtResolutionAndScale(context, 1280, 720, 3);
            assertSlotGridLayoutAtResolutionAndScale(context, 1280, 720, 4);

            context.runOnClient(minecraft -> {
                minecraft.options.guiScale().set(0);
                minecraft.resizeGui();
            });
            context.getInput().resizeWindow(TEST_WIDTH, TEST_HEIGHT);

            // 5b. Verify masked PasswordEditBox and Show/Hide toggle in HiveMindCreateHiveScreen (BL-021.14)
            context.setScreen(() -> {
                Minecraft mc = Minecraft.getInstance();
                return new HiveMindCreateHiveScreen(mc.gui.screen(), mc.gui.screen());
            });
            context.waitForScreen(HiveMindCreateHiveScreen.class);
            context.runOnClient(minecraft -> {
                Screen createScreen = minecraft.gui.screen();
                if (!(createScreen instanceof HiveMindCreateHiveScreen)) {
                    throw new AssertionError("Expected HiveMindCreateHiveScreen");
                }
                PasswordEditBox passwordBox = null;
                CycleButton<?> privacyBtn = null;
                Button toggleMaskBtn = null;
                String showLabel = Component.translatable("hivemind.gui.password.show").getString();
                for (var child : createScreen.children()) {
                    if (child instanceof AbstractWidget widget) {
                        assertWidgetInViewport(widget, createScreen.width, createScreen.height);
                    }
                    if (child instanceof PasswordEditBox box) {
                        passwordBox = box;
                    } else if (child instanceof CycleButton<?> cycle
                        && cycle.getMessage().getString().startsWith(Component.translatable("hivemind.gui.privacy.label").getString())) {
                        privacyBtn = cycle;
                    } else if (child instanceof Button btn && showLabel.equals(btn.getMessage().getString())) {
                        toggleMaskBtn = btn;
                    }
                }
                if (passwordBox == null || privacyBtn == null || toggleMaskBtn == null) {
                    throw new AssertionError("Expected PasswordEditBox, privacy CycleButton, and Show toggle button");
                }
                // Switch access mode until PASSWORD becomes active.
                for (int i = 0; i < HivePrivacyMode.values().length && !passwordBox.visible; i++) {
                    pressButton(privacyBtn);
                }
                if (!passwordBox.visible || !toggleMaskBtn.visible) {
                    throw new AssertionError("PasswordEditBox and Show toggle must become visible in PASSWORD mode");
                }
                passwordBox.setValue("secret99");
                if (!passwordBox.isMasked()) {
                    throw new AssertionError("PasswordEditBox must start masked");
                }
                if (passwordBox.createNarrationMessage().getString().contains("secret99")) {
                    throw new AssertionError("Masked PasswordEditBox narration must not expose plaintext password");
                }
                toggleMaskBtn.onPress(new KeyEvent(0, 0, 0));
                if (passwordBox.isMasked()) {
                    throw new AssertionError("Pressing Show button must unmask PasswordEditBox");
                }
            });

            context.setScreen(TitleScreen::new);
            context.waitForScreen(TitleScreen.class);

            // 6. Smoke-test joining and ticking a singleplayer world so client-side
            // world/player mixins (e.g. BiomeAmbientSoundsHandlerMixin) are exercised.
            try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
                singleplayer.getConnection().waitForChunksDownload();
                context.waitTicks(2);
                context.runOnClient(minecraft -> {
                    if (minecraft.player == null || minecraft.level == null) {
                        throw new AssertionError("Expected LocalPlayer and ClientLevel after joining singleplayer world");
                    }

                    // Verify InBedChatScreen wake-up chat ignores < 5 char WASD+space combos and preserves real messages
                    InBedChatScreen wasdWake = new InBedChatScreen("wa d", false);
                    minecraft.gui.setScreen(wasdWake);
                    wasdWake.onPlayerWokeUp();
                    if (minecraft.gui.screen() != null) {
                        throw new AssertionError("Wake-up chat with 'wa d' must close instead of staying open");
                    }

                    InBedChatScreen longWasdWake = new InBedChatScreen("wasdw", false);
                    minecraft.gui.setScreen(longWasdWake);
                    longWasdWake.onPlayerWokeUp();
                    if (!(minecraft.gui.screen() instanceof ChatScreen) || minecraft.gui.screen() instanceof InBedChatScreen) {
                        throw new AssertionError("Wake-up chat with 5+ chars ('wasdw') must keep ChatScreen open");
                    }

                    InBedChatScreen realMsgWake = new InBedChatScreen("oi", false);
                    minecraft.gui.setScreen(realMsgWake);
                    realMsgWake.onPlayerWokeUp();
                    if (!(minecraft.gui.screen() instanceof ChatScreen) || minecraft.gui.screen() instanceof InBedChatScreen) {
                        throw new AssertionError("Wake-up chat with non-WASD text ('oi') must keep ChatScreen open");
                    }
                    minecraft.gui.setScreen(null);

                    // 7. BL-021.25: opening primary Hive screen without sync must stay closed (no broken empty GUI).
                    ClientHiveState.reset();
                    ClientHiveActions.openPrimaryHiveScreen(minecraft, null);
                    if (minecraft.gui.screen() != null) {
                        throw new AssertionError("Pressing H without server sync must NOT open Hive screens");
                    }
                });

                // 8. BL-021.27 / .15 / .13: unmanaged team Leave button is disabled; managed team Leave/Kick/Promote
                // require ConfirmScreen and MemberList scroll survives state sync updates.
                java.util.UUID selfUuid = context.computeOnClient(mc -> mc.player.getUUID());
                java.util.UUID peerUuid = java.util.UUID.randomUUID();
                List<HiveMindStateSyncPayload.MemberSummary> manyMembers = new ArrayList<>();
                manyMembers.add(new HiveMindStateSyncPayload.MemberSummary(selfUuid, "SelfLead", true, true));
                manyMembers.add(new HiveMindStateSyncPayload.MemberSummary(peerUuid, "PeerAlly", true, false));
                for (int i = 0; i < 12; i++) {
                    manyMembers.add(new HiveMindStateSyncPayload.MemberSummary(java.util.UUID.randomUUID(), "Member" + i, false, false));
                }

                context.runOnClient(minecraft -> {
                    ClientHiveState.update(new HiveMindStateSyncPayload(
                        HiveMindData.TEAM_HIVE_PREFIX + "AdminLocked",
                        "AdminLocked",
                        false,
                        null,
                        "",
                        HivePrivacyMode.OPEN,
                        false,
                        false,
                        false,
                        false,
                        false,
                        false,
                        true,
                        HiveSettings.defaults(),
                        manyMembers,
                        List.of(),
                        List.of(),
                        List.of()
                    ));
                    ClientHiveActions.openPrimaryHiveScreen(minecraft, null);
                    if (!(minecraft.gui.screen() instanceof HiveMindActiveGroupScreen activeLockedScreen)) {
                        throw new AssertionError("Synced custom Hive must open HiveMindActiveGroupScreen");
                    }
                    Button lockedLeaveBtn = findButtonByText(activeLockedScreen, "hivemind.gui.leave_hive");
                    if (lockedLeaveBtn.active) {
                        throw new AssertionError("Leave button must be disabled on admin-assigned unmanaged team (BL-021.27)");
                    }
                });

                HiveMindStateSyncPayload managedLeaderPayload = new HiveMindStateSyncPayload(
                    HiveMindData.TEAM_HIVE_PREFIX + "ManagedAlpha",
                    "ManagedAlpha",
                    false,
                    selfUuid,
                    "SelfLead",
                    HivePrivacyMode.OPEN,
                    false,
                    false,
                    true,
                    true,
                    true,
                    false,
                    true,
                    HiveSettings.defaults(),
                    manyMembers,
                    List.of(),
                    List.of(),
                    List.of()
                );
                context.runOnClient(minecraft -> {
                    ClientHiveState.update(managedLeaderPayload);
                    minecraft.gui.setScreen(new HiveMindActiveGroupScreen(null));
                });
                context.waitForScreen(HiveMindActiveGroupScreen.class);

                double[] expectedMemberScroll = new double[1];
                ContainerObjectSelectionList<?>[] memberListRef = new ContainerObjectSelectionList<?>[1];
                context.runOnClient(minecraft -> {
                    HiveMindActiveGroupScreen screen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    ContainerObjectSelectionList<?> memberList = findSelectionList(screen);
                    memberList.setScrollAmount(24.0D);
                    expectedMemberScroll[0] = memberList.scrollAmount();
                    memberListRef[0] = memberList;
                    if (expectedMemberScroll[0] <= 0.0D) {
                        throw new AssertionError("Expected scrollable MemberList for 14 members");
                    }
                    ClientHiveState.update(managedLeaderPayload);
                });
                context.waitTicks(1);
                context.runOnClient(minecraft -> {
                    HiveMindActiveGroupScreen screen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    ContainerObjectSelectionList<?> memberList = findSelectionList(screen);
                    if (memberList != memberListRef[0]
                        || Math.abs(memberList.scrollAmount() - expectedMemberScroll[0]) > 0.01D) {
                        throw new AssertionError("MemberList scroll/widget must be preserved across state sync updates");
                    }

                    // Verify ConfirmScreen for Leave, Promote, and Kick (BL-021.15).
                    findButtonByText(screen, "hivemind.gui.leave_hive").onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof ConfirmScreen)) {
                        throw new AssertionError("Leave Hive must open a ConfirmScreen (BL-021.15)");
                    }
                    findButtonByAnyText(minecraft.gui.screen(), "gui.no", "gui.cancel").onPress(new KeyEvent(0, 0, 0));

                    ContainerObjectSelectionList<?> currentList = findSelectionList((HiveMindActiveGroupScreen) minecraft.gui.screen());
                    findRowButtonByText(currentList, "hivemind.gui.promote_short").onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof ConfirmScreen)) {
                        throw new AssertionError("Promote Leader must open a ConfirmScreen (BL-021.15)");
                    }
                    findButtonByAnyText(minecraft.gui.screen(), "gui.no", "gui.cancel").onPress(new KeyEvent(0, 0, 0));

                    currentList = findSelectionList((HiveMindActiveGroupScreen) minecraft.gui.screen());
                    findRowButtonByText(currentList, "hivemind.gui.kick_short").onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof ConfirmScreen)) {
                        throw new AssertionError("Kick Member must open a ConfirmScreen (BL-021.15)");
                    }
                    findButtonByAnyText(minecraft.gui.screen(), "gui.no", "gui.cancel").onPress(new KeyEvent(0, 0, 0));

                    // 8b. BL-021.23: Last-member Leave & Disband ConfirmScreens
                    String soloHiveId = HiveMindData.TEAM_HIVE_PREFIX + "SoloLead";
                    ClientHiveState.update(new HiveMindStateSyncPayload(
                        soloHiveId,
                        "SoloLead",
                        false,
                        selfUuid,
                        "SelfLead",
                        HivePrivacyMode.OPEN,
                        false,
                        false,
                        true,
                        true,
                        true,
                        false,
                        true,
                        HiveSettings.defaults(),
                        List.of(new HiveMindStateSyncPayload.MemberSummary(selfUuid, "SelfLead", true, true)),
                        List.of(),
                        List.of(),
                        List.of()
                    ));
                    minecraft.gui.setScreen(new HiveMindActiveGroupScreen(null));
                    HiveMindActiveGroupScreen soloScreen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    findButtonByText(soloScreen, "hivemind.gui.leave_hive").onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof ConfirmScreen lastMemberConfirm)
                        || !lastMemberConfirm.getTitle().getString().contains("SoloLead")) {
                        throw new AssertionError("Last-member Leave must open ConfirmScreen naming the Hive (BL-021.23)");
                    }
                    findButtonByAnyText(lastMemberConfirm, "gui.no", "gui.cancel").onPress(new KeyEvent(0, 0, 0));

                    minecraft.gui.setScreen(new HiveMindManageHiveScreen(soloScreen, null));
                    HiveMindManageHiveScreen manageScreen = (HiveMindManageHiveScreen) minecraft.gui.screen();
                    findButtonByText(manageScreen, "hivemind.gui.disband").onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof ConfirmScreen disbandConfirm)
                        || !disbandConfirm.getTitle().getString().contains("SoloLead")) {
                        throw new AssertionError("Disband Hive must open ConfirmScreen naming the Hive (BL-021.23)");
                    }
                    findButtonByAnyText(disbandConfirm, "gui.no", "gui.cancel").onPress(new KeyEvent(0, 0, 0));
                });

                // 9. BL-021.26 / .13: GroupListScreen preserves scroll across syncs and waits for server
                // confirmation before navigating to ActiveGroupScreen when accepting an invite.
                String betaId = HiveMindData.TEAM_HIVE_PREFIX + "Beta";
                List<HiveMindStateSyncPayload.HiveSummary> manyHives = new ArrayList<>();
                manyHives.add(new HiveMindStateSyncPayload.HiveSummary(
                    HiveMindData.DEFAULT_HIVE_ID, "world", HivePrivacyMode.OPEN, "", 1, 1, false, true
                ));
                for (int i = 0; i < 10; i++) {
                    manyHives.add(new HiveMindStateSyncPayload.HiveSummary(
                        HiveMindData.TEAM_HIVE_PREFIX + "Hive" + i, "Hive" + i, HivePrivacyMode.OPEN, "Lead" + i, 1, 1, false, false
                    ));
                }
                HiveMindStateSyncPayload worldWithInvite = new HiveMindStateSyncPayload(
                    HiveMindData.DEFAULT_HIVE_ID,
                    "world",
                    true,
                    null,
                    "",
                    HivePrivacyMode.OPEN,
                    false,
                    false,
                    false,
                    false,
                    true,
                    false,
                    true,
                    HiveSettings.defaults(),
                    List.of(),
                    manyHives,
                    List.of(new HiveMindStateSyncPayload.InviteSummary(betaId, "Beta", "BetaLead")),
                    List.of()
                );
                context.runOnClient(minecraft -> {
                    ClientHiveState.update(worldWithInvite);
                    minecraft.gui.setScreen(new HiveMindGroupListScreen(null));
                });
                context.waitForScreen(HiveMindGroupListScreen.class);

                double[] expectedGroupScroll = new double[1];
                ContainerObjectSelectionList<?>[] groupListRef = new ContainerObjectSelectionList<?>[1];
                context.runOnClient(minecraft -> {
                    HiveMindGroupListScreen groupListScreen = (HiveMindGroupListScreen) minecraft.gui.screen();
                    ContainerObjectSelectionList<?> groupList = findSelectionList(groupListScreen);
                    groupList.setScrollAmount(20.0D);
                    expectedGroupScroll[0] = groupList.scrollAmount();
                    groupListRef[0] = groupList;
                    ClientHiveState.update(worldWithInvite);
                });
                context.waitTicks(1);
                context.runOnClient(minecraft -> {
                    HiveMindGroupListScreen groupListScreen = (HiveMindGroupListScreen) minecraft.gui.screen();
                    ContainerObjectSelectionList<?> groupList = findSelectionList(groupListScreen);
                    if (groupList != groupListRef[0]
                        || Math.abs(groupList.scrollAmount() - expectedGroupScroll[0]) > 0.01D) {
                        throw new AssertionError("GroupList scroll/widget must be preserved across state sync updates");
                    }

                    // Clicking Accept Invite must NOT switch screens until server confirms new Hive!
                    Button acceptBtn = findRowButtonByText(groupList, "hivemind.gui.invite.accept");
                    acceptBtn.onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof HiveMindGroupListScreen)) {
                        throw new AssertionError("Accept Invite must wait for server confirmation before switching screens (BL-021.26)");
                    }

                    ClientHiveState.update(new HiveMindStateSyncPayload(
                        betaId,
                        "Beta",
                        false,
                        peerUuid,
                        "BetaLead",
                        HivePrivacyMode.INVITE_ONLY,
                        false,
                        false,
                        false,
                        false,
                        true,
                        false,
                        true,
                        HiveSettings.defaults(),
                        List.of(new HiveMindStateSyncPayload.MemberSummary(peerUuid, "BetaLead", true, true)),
                        manyHives,
                        List.of(),
                        List.of()
                    ));
                });
                context.waitForScreen(HiveMindActiveGroupScreen.class);

                // 10. TD-019: showCardImmediateForTest must keep fixed progress bar across ToastManager updates.
                List<ClientOnboardingToastController.ToastSpec> toastSpecs = ClientOnboardingToastController.buildCards(
                    new HiveMindOnboardingPayload("default", 0, 100, true, true, true)
                );
                context.runOnClient(minecraft -> {
                    minecraft.gui.setScreen(null);
                    ClientOnboardingToastController.showCardImmediateForTest(minecraft, toastSpecs.get(1), 0.45F);
                });
                context.waitTicks(16);
                context.runOnClient(minecraft -> {
                    HiveMindOnboardingToast toast = ClientOnboardingToastController.getActiveToastForTest();
                    if (toast == null || Math.abs(toast.getProgressForTest() - 0.45F) > 1.0E-4F) {
                        throw new AssertionError("Fixed test toast progress must not be overwritten by ToastManager.update (TD-019)");
                    }
                    ClientOnboardingToastController.reset();
                    minecraft.gui.toastManager().clear();
                    ClientHiveState.reset();
                    minecraft.gui.setScreen(null);

                    // 11. Verify Shared Storage opener banner renders cleanly on ContainerScreen and clears on close
                    net.minecraft.world.inventory.ChestMenu previewMenu = net.minecraft.world.inventory.ChestMenu.threeRows(
                        77,
                        minecraft.player.getInventory()
                    );
                    net.iakee.hivemind.client.ClientSharedStorageState.update(
                        net.iakee.hivemind.network.HiveMindSharedStoragePayload.opened(77, selfUuid, "SelfLead")
                    );
                    minecraft.player.containerMenu = previewMenu;
                    minecraft.gui.setScreen(new net.minecraft.client.gui.screens.inventory.ContainerScreen(
                        previewMenu,
                        minecraft.player.getInventory(),
                        Component.translatable("container.chest")
                    ));
                });
                context.waitTicks(2);
                context.runOnClient(minecraft -> {
                    if (!"SelfLead".equals(net.iakee.hivemind.client.ClientSharedStorageState.getOpenerNameForMenu(minecraft.player.containerMenu))) {
                        throw new AssertionError("Expected opener name 'SelfLead' for active shared storage ContainerScreen");
                    }
                    minecraft.gui.setScreen(null);
                    minecraft.player.containerMenu = minecraft.player.inventoryMenu;
                    if (net.iakee.hivemind.client.ClientSharedStorageState.getContainerId() != -1) {
                        throw new AssertionError("Closing ContainerScreen must clear ClientSharedStorageState");
                    }

                    // 12. Verify OP gain auto-closes open Hive menu, solo leave warning opens, and join requests render
                    HiveMindStateSyncPayload nonOpWorld = new HiveMindStateSyncPayload(
                        HiveMindData.DEFAULT_HIVE_ID,
                        "Spawn",
                        true,
                        true,
                        null,
                        "",
                        HivePrivacyMode.OPEN,
                        false,
                        false,
                        false,
                        false,
                        false,
                        true,
                        false,
                        true,
                        true,
                        "Spawn",
                        net.iakee.hivemind.config.DefaultHiveJoinMode.EVERYONE,
                        "",
                        HiveSettings.defaults(),
                        List.of(),
                        List.of(
                            new HiveMindStateSyncPayload.HiveSummary(HiveMindData.DEFAULT_HIVE_ID, "Spawn", HivePrivacyMode.OPEN, "", 1, 1, false, true),
                            new HiveMindStateSyncPayload.HiveSummary(betaId, "Beta", HivePrivacyMode.INVITE_ONLY, "BetaLead", 1, 1, false, false)
                        ),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                    );
                    ClientHiveState.update(nonOpWorld);
                    minecraft.gui.setScreen(new HiveMindGroupListScreen(null));
                });
                context.waitForScreen(HiveMindGroupListScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindGroupListScreen listScreen = (HiveMindGroupListScreen) minecraft.gui.screen();
                    ContainerObjectSelectionList<?> list = findSelectionList(listScreen);
                    // Non-OP can Request INVITE_ONLY Beta and Leave default Spawn when allowNoHive=true
                    findRowButtonByText(list, "hivemind.gui.request_short");
                    Button leaveDefaultBtn = findRowButtonByText(list, "hivemind.gui.leave_short");
                    leaveDefaultBtn.onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof ConfirmScreen soloConfirm)
                        || !soloConfirm.getTitle().getString().contains("Spawn")) {
                        throw new AssertionError("Leaving with allowNoHive enabled must show wipe/respawn ConfirmScreen");
                    }
                    findButtonByAnyText(soloConfirm, "gui.no", "gui.cancel").onPress(new KeyEvent(0, 0, 0));
                    if (!(minecraft.gui.screen() instanceof HiveMindGroupListScreen)) {
                        throw new AssertionError("Cancelling solo leave must return to GroupListScreen");
                    }

                    // Simulate receiving OP while GroupListScreen is open -> screen must close automatically
                    ClientHiveState.update(new HiveMindStateSyncPayload(
                        HiveMindData.DEFAULT_HIVE_ID,
                        "Spawn",
                        true,
                        true,
                        null,
                        "",
                        HivePrivacyMode.OPEN,
                        false,
                        true,
                        false,
                        true,
                        true,
                        true,
                        false,
                        true,
                        true,
                        "Spawn",
                        net.iakee.hivemind.config.DefaultHiveJoinMode.EVERYONE,
                        "",
                        HiveSettings.defaults(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                    ));
                });
                context.waitTicks(2);
                context.runOnClient(minecraft -> {
                    if (minecraft.gui.screen() != null) {
                        throw new AssertionError("Gaining OP while a Hive menu is open must close it so OP options show on reopen");
                    }

                    // ActiveGroupScreen displays incoming JoinRequestEntry accept/decline to non-OP member when allowed
                    ClientHiveState.update(new HiveMindStateSyncPayload(
                        betaId,
                        "Beta",
                        true,
                        false,
                        peerUuid,
                        "BetaLead",
                        HivePrivacyMode.INVITE_ONLY,
                        false,
                        false,
                        false,
                        false,
                        true,
                        true,
                        false,
                        true,
                        false,
                        "world",
                        net.iakee.hivemind.config.DefaultHiveJoinMode.EVERYONE,
                        "",
                        HiveSettings.defaults(),
                        List.of(
                            new HiveMindStateSyncPayload.MemberSummary(peerUuid, "BetaLead", true, true),
                            new HiveMindStateSyncPayload.MemberSummary(selfUuid, "Player", false, true)
                        ),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(new HiveMindStateSyncPayload.JoinRequestSummary(java.util.UUID.randomUUID(), "Seeker", "world")),
                        List.of()
                    ));
                    minecraft.gui.setScreen(new HiveMindActiveGroupScreen(null));
                });
                context.waitForScreen(HiveMindActiveGroupScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindActiveGroupScreen activeScreen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    findButtonByText(activeScreen, "hivemind.gui.invite.button");
                    ContainerObjectSelectionList<?> memberList = findSelectionList(activeScreen);
                    findRowButtonByText(memberList, "hivemind.gui.invite.accept");
                    findRowButtonByText(memberList, "hivemind.gui.invite.decline");

                    // 10. Loop-free navigation: Manage Hives <-> Sharing Rules redirects without stacking loops
                    java.util.UUID leaderUuid = minecraft.player.getUUID();
                    String leaderName = minecraft.player.getScoreboardName();
                    ClientHiveState.update(new HiveMindStateSyncPayload(
                        HiveMindData.TEAM_HIVE_PREFIX + "TestHive",
                        "TestHive",
                        false,
                        leaderUuid,
                        leaderName,
                        HivePrivacyMode.OPEN,
                        false,
                        false,
                        true,
                        true,
                        true,
                        true,
                        true,
                        HiveSettings.defaults(),
                        List.of(new HiveMindStateSyncPayload.MemberSummary(leaderUuid, leaderName, true, true)),
                        List.of(),
                        List.of(),
                        List.of()
                    ));
                    minecraft.gui.setScreen(new HiveMindActiveGroupScreen(null));
                });
                context.waitForScreen(HiveMindActiveGroupScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindActiveGroupScreen activeScreen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    findButtonByText(activeScreen, "hivemind.gui.sharing_settings").onPress(new KeyEvent(0, 0, 0));
                });
                context.waitForScreen(HiveMindSettingsScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                    if (!(settingsScreen.getLastScreen() instanceof HiveMindActiveGroupScreen)) {
                        throw new AssertionError("Direct Sharing Rules from ActiveGroup must allow 1-step back to ActiveGroup");
                    }
                    Button manageHivesBtn = (Button) findWidgetByPrefix(collectOptionWidgets(settingsScreen), "hivemind.settings.manage_hives");
                    manageHivesBtn.onPress(new KeyEvent(0, 0, 0));
                });
                context.waitForScreen(HiveMindActiveGroupScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindActiveGroupScreen activeScreen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    if (activeScreen.getParentScreen() != null) {
                        throw new AssertionError("Redirecting back to Manage Hives must NOT stack HiveMindSettingsScreen as parent");
                    }
                    minecraft.gui.setScreen(new HiveMindSettingsScreen(new TitleScreen(), minecraft.options));
                });
                context.waitForScreen(HiveMindSettingsScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                    Button manageHivesBtn = (Button) findWidgetByPrefix(collectOptionWidgets(settingsScreen), "hivemind.settings.manage_hives");
                    manageHivesBtn.onPress(new KeyEvent(0, 0, 0));
                });
                context.waitForScreen(HiveMindActiveGroupScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindActiveGroupScreen activeScreen = (HiveMindActiveGroupScreen) minecraft.gui.screen();
                    findButtonByText(activeScreen, "hivemind.gui.sharing_settings").onPress(new KeyEvent(0, 0, 0));
                });
                context.waitForScreen(HiveMindSettingsScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                    if (!(settingsScreen.getLastScreen() instanceof TitleScreen)) {
                        throw new AssertionError("Redirecting back to Sharing Rules must preserve TitleScreen external root without loop");
                    }
                    // Also open in-world Slot Grid, toggle Main Only, Save, and verify Settings updates & returns cleanly
                    Button slotsBtn = (Button) findWidgetByPrefix(collectOptionWidgets(settingsScreen), "hivemind.settings.configure_slots", 36);
                    slotsBtn.onPress(new KeyEvent(0, 0, 0));
                });
                context.waitForScreen(HiveMindInventorySlotsScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindInventorySlotsScreen slotScreen = (HiveMindInventorySlotsScreen) minecraft.gui.screen();
                    findButtonByText(slotScreen, "hivemind.slots.preset.main").onPress(new KeyEvent(0, 0, 0));
                    findButtonByText(slotScreen, "hivemind.gui.save").onPress(new KeyEvent(0, 0, 0));
                });
                context.waitForScreen(HiveMindSettingsScreen.class);
                context.runOnClient(minecraft -> {
                    HiveMindSettingsScreen settingsScreen = (HiveMindSettingsScreen) minecraft.gui.screen();
                    settingsScreen.onClose();
                });
                context.waitForScreen(TitleScreen.class);
                context.runOnClient(minecraft -> {
                    ClientHiveState.reset();
                    minecraft.gui.setScreen(null);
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

    private static void assertWidgetInViewport(AbstractWidget widget, int width, int height) {
        if (widget.getX() < 0
            || widget.getY() < 0
            || widget.getX() + widget.getWidth() > width
            || widget.getY() + widget.getHeight() > height) {
            throw new AssertionError("Widget outside the 640x360 viewport: " + widget.getMessage().getString());
        }
    }

    private static OptionsList findOptionsList(HiveMindSettingsScreen screen) {
        for (var child : screen.children()) {
            if (child instanceof OptionsList list) {
                return list;
            }
        }
        throw new AssertionError("OptionsList not found in HiveMindSettingsScreen");
    }

    private static List<AbstractWidget> collectOptionWidgets(HiveMindSettingsScreen screen) {
        OptionsList list = findOptionsList(screen);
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

    private static CycleButton<?> findCycleButtonByPrefix(List<AbstractWidget> widgets, String translationKey) {
        AbstractWidget widget = findWidgetByPrefix(widgets, translationKey);
        if (widget instanceof CycleButton<?> cycle) {
            return cycle;
        }
        throw new AssertionError("Expected CycleButton for key " + translationKey);
    }

    private static AbstractWidget findWidgetByPrefix(List<AbstractWidget> widgets, String translationKey, Object... args) {
        String label = Component.translatable(translationKey, args).getString();
        String prefix = label.contains(":") ? label.substring(0, label.indexOf(':')) : label;
        for (AbstractWidget widget : widgets) {
            if (widget.getMessage().getString().startsWith(prefix)) {
                return widget;
            }
        }
        throw new AssertionError("Widget not found for translation key " + translationKey + " (prefix=" + prefix + ")");
    }

    private static Button findFooterButton(HiveMindSettingsScreen screen, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && label.equals(button.getMessage().getString())) {
                return button;
            }
        }
        throw new AssertionError("Footer button not found: " + translationKey);
    }

    private static void pressButton(CycleButton<?> button) {
        button.onPress(new KeyEvent(0, 0, 0));
    }

    private static ContainerObjectSelectionList<?> findSelectionList(Screen screen) {
        for (var child : screen.children()) {
            if (child instanceof ContainerObjectSelectionList<?> list) {
                return list;
            }
        }
        throw new AssertionError("ContainerObjectSelectionList not found in " + screen.getClass().getSimpleName());
    }

    private static Button findButtonByText(Screen screen, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button && label.equals(button.getMessage().getString())) {
                return button;
            }
        }
        throw new AssertionError("Button not found in " + screen.getClass().getSimpleName() + ": " + translationKey);
    }

    private static Button findButtonByAnyText(Screen screen, String... translationKeys) {
        for (String key : translationKeys) {
            String label = Component.translatable(key).getString();
            for (var child : screen.children()) {
                if (child instanceof Button button && label.equals(button.getMessage().getString())) {
                    return button;
                }
            }
        }
        throw new AssertionError("Button not found in " + screen.getClass().getSimpleName() + " for keys: " + List.of(translationKeys));
    }

    private static Button findRowButtonByText(ContainerObjectSelectionList<?> list, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        for (Object obj : list.children()) {
            if (obj instanceof ContainerEventHandler entry) {
                for (var child : entry.children()) {
                    if (child instanceof Button button && label.equals(button.getMessage().getString())) {
                        return button;
                    }
                }
            }
        }
        throw new AssertionError("Row button not found: " + translationKey);
    }

    private static void assertKeyboardNavigationReachesWidgets(HiveMindSettingsScreen screen) {
        int focusSteps = 0;
        FocusNavigationEvent forward = new FocusNavigationEvent.TabNavigation(true);
        for (int i = 0; i < 40; i++) {
            ComponentPath path = screen.nextFocusPath(forward);
            if (path == null) {
                break;
            }
            path.applyFocus(true);
            focusSteps++;
        }
        if (focusSteps < 5) {
            throw new AssertionError("Expected keyboard Tab navigation to traverse multiple HiveMindSettingsScreen widgets, got " + focusSteps);
        }
        FocusNavigationEvent backward = new FocusNavigationEvent.TabNavigation(false);
        ComponentPath backPath = screen.nextFocusPath(backward);
        if (backPath == null) {
            throw new AssertionError("Expected Shift+Tab backward focus navigation to succeed");
        }
        backPath.applyFocus(true);
        screen.setFocused(null);
    }

    private static void assertNarrationsNonEmpty(List<AbstractWidget> widgets, String groupName) {
        for (AbstractWidget widget : widgets) {
            if (!widget.visible) {
                continue;
            }
            List<String> lines = new ArrayList<>();
            NarrationElementOutput collector = new NarrationElementOutput() {
                @Override
                public void add(NarratedElementType type, NarrationThunk<?> thunk) {
                    thunk.getText(lines::add);
                }

                @Override
                public NarrationElementOutput nest() {
                    return this;
                }

                @Override
                public NarrationTrigger narrationTrigger() {
                    return NarrationTrigger.KEYBOARD;
                }
            };
            widget.updateNarration(collector);
            boolean hasNonBlank = lines.stream().anyMatch(s -> s != null && !s.isBlank());
            if (!hasNonBlank) {
                throw new AssertionError("Empty narration in " + groupName + " for widget: " + widget.getMessage().getString());
            }
        }
    }

    private static void assertLayoutAtResolutionAndScale(
        ClientGameTestContext context,
        int windowWidth,
        int windowHeight,
        int guiScale
    ) {
        context.getInput().resizeWindow(windowWidth, windowHeight);
        context.runOnClient(minecraft -> {
            minecraft.options.guiScale().set(guiScale);
            minecraft.resizeGui();
            minecraft.gui.setScreen(new HiveMindSettingsScreen(new TitleScreen(), minecraft.options));
        });
        context.waitForScreen(HiveMindSettingsScreen.class);
        context.runOnClient(minecraft -> {
            HiveMindSettingsScreen screen = (HiveMindSettingsScreen) minecraft.gui.screen();
            OptionsList list = findOptionsList(screen);
            list.setScrollAmount(Double.MAX_VALUE);
            Button resetBtn = findFooterButton(screen, "hivemind.settings.reset");
            Button doneBtn = findFooterButton(screen, "gui.done");
            assertWidgetInViewport(resetBtn, screen.width, screen.height);
            assertWidgetInViewport(doneBtn, screen.width, screen.height);
            if (resetBtn.getX() + resetBtn.getWidth() > doneBtn.getX()) {
                throw new AssertionError("Footer overlap at " + windowWidth + "x" + windowHeight + " guiScale=" + guiScale);
            }
            for (AbstractWidget widget : collectOptionWidgets(screen)) {
                if (widget instanceof CycleButton<?> button) {
                    int textWidth = minecraft.font.width(button.getMessage());
                    if (textWidth > button.getWidth() - 8) {
                        throw new AssertionError(
                            "Button label clipped at " + windowWidth + "x" + windowHeight + " guiScale=" + guiScale
                                + ": " + button.getMessage().getString()
                        );
                    }
                }
            }
        });
    }

    private static void assertSlotGridLayoutAtResolutionAndScale(
        ClientGameTestContext context,
        int windowWidth,
        int windowHeight,
        int guiScale
    ) {
        context.getInput().resizeWindow(windowWidth, windowHeight);
        context.runOnClient(minecraft -> {
            minecraft.options.guiScale().set(guiScale);
            minecraft.resizeGui();
            minecraft.gui.setScreen(new HiveMindInventorySlotsScreen(new TitleScreen()));
        });
        context.waitForScreen(HiveMindInventorySlotsScreen.class);
        context.runOnClient(minecraft -> {
            HiveMindInventorySlotsScreen screen = (HiveMindInventorySlotsScreen) minecraft.gui.screen();
            for (var child : screen.children()) {
                if (child instanceof AbstractWidget widget) {
                    assertWidgetInViewport(widget, screen.width, screen.height);
                }
            }
        });
    }
}
