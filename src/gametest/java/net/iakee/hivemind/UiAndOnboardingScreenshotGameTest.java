package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientOnboardingToastController;
import net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen;
import net.iakee.hivemind.client.gui.HiveMindCreateHiveScreen;
import net.iakee.hivemind.client.gui.HiveMindHubScreen;
import net.iakee.hivemind.client.gui.HiveMindInventorySlotsScreen;
import net.iakee.hivemind.client.gui.HiveMindInviteScreen;
import net.iakee.hivemind.client.gui.HiveMindManageHiveScreen;
import net.iakee.hivemind.client.gui.HiveMindPasswordScreen;
import net.iakee.hivemind.client.gui.HiveMindSettingsHubScreen;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveJoinMessageFormatter;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.effect.HiveMindMobEffects;
import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindAirFeedPayload;
import net.iakee.hivemind.network.HiveMindBondSyncPayload;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindFoodFeedPayload;
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Opt-in visual capture of the reorganized Settings UI, join chat summaries + hover tooltip,
 * and visitor onboarding tutorial toast cards in {@code en_us}.
 *
 * <p>Runs only when {@code HIVEMIND_UI_SCREENSHOTS_DIR} is set.
 */
public final class UiAndOnboardingScreenshotGameTest implements FabricClientGameTest {
    private static final String OUTPUT_ENV = "HIVEMIND_UI_SCREENSHOTS_DIR";
    private static final int DESKTOP_WIDTH = 1280;
    private static final int DESKTOP_HEIGHT = 720;
    private static final int COMPACT_WIDTH = 640;
    private static final int COMPACT_HEIGHT = 360;

    @Override
    public void runTest(ClientGameTestContext context) {
        String outputDir = System.getenv(OUTPUT_ENV);
        if (outputDir == null || outputDir.isBlank()) {
            return;
        }
        Path destination = Path.of(outputDir).toAbsolutePath();
        try {
            Files.createDirectories(destination);
        } catch (Exception e) {
            throw new AssertionError("Cannot create screenshot directory " + destination, e);
        }

        context.runOnClient(minecraft -> {
            minecraft.options.pauseOnLostFocus = false;
            minecraft.options.languageCode = "en_us";
            minecraft.options.guiScale().set(2);
            minecraft.resizeGui();
        });

        captureSettingsScreenshots(context, destination);
        captureWorldChatAndToastScreenshots(context, destination);

        context.restoreDefaultGameOptions();
    }

    private static void captureSettingsScreenshots(ClientGameTestContext context, Path destination) {
        context.getInput().resizeWindow(DESKTOP_WIDTH, DESKTOP_HEIGHT);
        context.waitTicks(2);

        context.runOnClient(minecraft ->
            minecraft.gui.setScreen(new OptionsScreen(new TitleScreen(), minecraft.options))
        );
        context.waitFor(minecraft -> minecraft.gui.screen() instanceof OptionsScreen);
        context.waitTicks(2);
        takeShot(context, destination, "menu-00-options-button");

        context.runOnClient(minecraft -> {
            HiveMindConfig.resetToDefaults();
            minecraft.gui.setScreen(new HiveMindSettingsHubScreen(minecraft.gui.screen()));
        });
        context.waitFor(minecraft -> minecraft.gui.screen() instanceof HiveMindHubScreen);
        context.waitTicks(2);

        AtomicReference<Double> maxScrollRef = new AtomicReference<>(0.0);
        AtomicReference<Integer> stepSizeRef = new AtomicReference<>(140);
        context.runOnClient(minecraft -> {
            ContainerObjectSelectionList<?> list = findSettingsList((HiveMindHubScreen) minecraft.gui.screen());
            list.setScrollAmount(0.0);
            maxScrollRef.set((double) list.maxScrollAmount());
            stepSizeRef.set(Math.max(120, list.getHeight() - 36));
        });
        context.waitTicks(2);
        takeShot(context, destination, "01-settings-1280x720-top");

        double maxScroll = maxScrollRef.get();
        int step = stepSizeRef.get();
        int page = 2;
        for (double scroll = step; scroll < maxScroll - 20.0; scroll += step, page++) {
            double targetScroll = scroll;
            context.runOnClient(minecraft -> {
                ContainerObjectSelectionList<?> list = findSettingsList((HiveMindHubScreen) minecraft.gui.screen());
                list.setScrollAmount(targetScroll);
            });
            context.waitTicks(2);
            takeShot(context, destination, String.format("%02d-settings-1280x720-page%d", page, page));
        }

        context.runOnClient(minecraft -> {
            ContainerObjectSelectionList<?> list = findSettingsList((HiveMindHubScreen) minecraft.gui.screen());
            list.setScrollAmount(Double.MAX_VALUE);
        });
        context.waitTicks(2);
        takeShot(context, destination, String.format("%02d-settings-1280x720-bottom", page));

        // Compact 640x360 viewport check
        context.getInput().resizeWindow(COMPACT_WIDTH, COMPACT_HEIGHT);
        context.runOnClient(minecraft -> {
            minecraft.options.guiScale().set(1);
            minecraft.resizeGui();
            ContainerObjectSelectionList<?> list = findSettingsList((HiveMindHubScreen) minecraft.gui.screen());
            list.setScrollAmount(0.0);
        });
        context.waitTicks(2);
        takeShot(context, destination, String.format("%02d-settings-640x360-top", page + 1));

        context.runOnClient(minecraft -> {
            minecraft.options.guiScale().set(2);
            minecraft.resizeGui();
            minecraft.gui.setScreen(null);
        });
        context.getInput().resizeWindow(DESKTOP_WIDTH, DESKTOP_HEIGHT);
        context.waitTicks(2);
    }

    private static void captureWorldChatAndToastScreenshots(ClientGameTestContext context, Path destination) {
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getConnection().waitForChunksDownload();
            singleplayer.getServer().runCommand("gamemode survival @a");
            singleplayer.getServer().runCommand("time set noon");
            singleplayer.getServer().runCommand("weather clear");
            context.waitTicks(12);

            context.runOnClient(minecraft -> {
                ClientOnboardingToastController.reset();
                minecraft.gui.toastManager().clear();
                minecraft.gui.hud.getChat().clearMessages(true);
            });
            context.waitTicks(2);

            captureMultiplayerHudAndEffectsScreenshots(context, singleplayer, destination);
            captureMenuScreenshots(context, destination);

            List<String> crowdNames = new ArrayList<>();
            crowdNames.add("Bob");
            for (int i = 1; i <= 42; i++) {
                crowdNames.add("Member" + i);
            }

            Component soloMsg = HiveJoinMessageFormatter.buildJoinSummaryMessage("default", List.of(), 100);
            Component oneMsg = HiveJoinMessageFormatter.buildJoinSummaryMessage("default", List.of("Bob"), 100);
            Component smallMsg = HiveJoinMessageFormatter.buildJoinSummaryMessage("team:builders", List.of("Bob", "Carol", "Dave"), 80);
            Component crowdMsg = HiveJoinMessageFormatter.buildJoinSummaryMessage("team:swarm", crowdNames, 75);

            // 1. Chat variants & truncated hover tooltip
            context.runOnClient(minecraft -> {
                ClientOnboardingToastController.reset();
                minecraft.gui.toastManager().clear();
                ChatComponent chat = minecraft.gui.hud.getChat();
                chat.clearMessages(true);
                chat.addClientSystemMessage(soloMsg);
                chat.addClientSystemMessage(oneMsg);
                chat.addClientSystemMessage(smallMsg);
                chat.addClientSystemMessage(crowdMsg);
                minecraft.gui.setScreen(new ChatScreen("", false));
            });
            context.waitFor(minecraft -> minecraft.gui.screen() instanceof ChatScreen);
            context.getInput().setCursorPos(20.0, 20.0);
            context.waitTicks(2);
            takeShot(context, destination, "chat-01-join-variants");

            AtomicReference<double[]> hoverWinCoords = new AtomicReference<>(new double[]{200.0, 200.0});
            context.runOnClient(minecraft -> {
                Font font = minecraft.font;
                double chatScale = minecraft.options.chatScale().get();
                int scaledMaxWidth = Mth.ceil(ChatComponent.getWidth(minecraft.options.chatWidth().get()) / chatScale);
                List<FormattedCharSequence> wrapped = ComponentRenderUtils.wrapComponents(crowdMsg, scaledMaxWidth, font);
                int targetLineIdx = wrapped.size() - 1;
                double spanMidX = 40.0;
                java.util.regex.Pattern othersPattern = java.util.regex.Pattern.compile("\\d+ others?");
                for (int i = 0; i < wrapped.size(); i++) {
                    String plain = toPlainString(wrapped.get(i));
                    java.util.regex.Matcher matcher = othersPattern.matcher(plain);
                    if (matcher.find()) {
                        targetLineIdx = i;
                        int beforeWidth = font.width(plain.substring(0, matcher.start()));
                        int spanWidth = font.width(matcher.group());
                        spanMidX = beforeWidth + spanWidth / 2.0;
                        break;
                    }
                }
                int lineFromBottom = (wrapped.size() - 1) - targetLineIdx;
                int guiHeight = minecraft.getWindow().getGuiScaledHeight();
                double chatBottom = Mth.floor((guiHeight - 40) / chatScale);
                double chatLineSpacing = minecraft.options.chatLineSpacing().get();
                int entryHeight = (int) (9 * (chatLineSpacing + 1.0));
                int entryBottomToMessageY = (int) Math.round(8.0 * (chatLineSpacing + 1.0) - 4.0 * chatLineSpacing);
                double entryBottom = chatBottom - lineFromBottom * entryHeight;
                double textTop = entryBottom - entryBottomToMessageY;
                double guiX = (4.0 + spanMidX) * chatScale;
                double guiY = (textTop + 4.5) * chatScale;

                double scaleX = (double) minecraft.getWindow().getScreenWidth() / minecraft.getWindow().getGuiScaledWidth();
                double scaleY = (double) minecraft.getWindow().getScreenHeight() / minecraft.getWindow().getGuiScaledHeight();
                hoverWinCoords.set(new double[]{guiX * scaleX, guiY * scaleY});
            });
            double[] winCoords = hoverWinCoords.get();
            context.getInput().setCursorPos(winCoords[0], winCoords[1]);
            context.waitTicks(3);
            takeShot(context, destination, "chat-02-hover-tooltip");

            // Close chat before capturing toast cards cleanly
            context.runOnClient(minecraft -> {
                minecraft.gui.hud.getChat().clearMessages(true);
                minecraft.gui.setScreen(null);
            });
            context.waitTicks(2);

            // 2. Onboarding Toast cards showcase
            List<ClientOnboardingToastController.ToastSpec> soloFullCards = ClientOnboardingToastController.buildCards(
                new HiveMindOnboardingPayload("default", 0, 100, true, true, true)
            );
            List<ClientOnboardingToastController.ToastSpec> crowdPartialCards = ClientOnboardingToastController.buildCards(
                new HiveMindOnboardingPayload("swarm", 4, 65, true, true, false)
            );

            captureToastCard(context, destination, "toast-01-link-solo", soloFullCards.get(0), 0.35F);
            captureToastCard(context, destination, "toast-02-link-members", crowdPartialCards.get(0), 0.35F);
            captureToastCard(context, destination, "toast-03-affinity-full", soloFullCards.get(1), 0.45F);
            captureToastCard(context, destination, "toast-04-affinity-partial", crowdPartialCards.get(1), 0.45F);
            captureToastCard(context, destination, "toast-05-shared-traits", soloFullCards.get(2), 0.60F);
            captureToastCard(context, destination, "toast-06-commands-guide", soloFullCards.get(3), 0.80F);

            context.runOnClient(minecraft -> {
                ClientOnboardingToastController.reset();
                minecraft.gui.toastManager().clear();
            });
        }
    }

    private static void captureMenuScreenshots(ClientGameTestContext context, Path destination) {
        String currentHiveId = HiveMindData.TEAM_HIVE_PREFIX + "Johnson";
        String passwordHiveId = HiveMindData.TEAM_HIVE_PREFIX + "LongName";

        context.runOnClient(minecraft -> {
            UUID self = minecraft.player.getUUID();
            List<HiveMindStateSyncPayload.MemberSummary> currentMembers = List.of(
                new HiveMindStateSyncPayload.MemberSummary(self, minecraft.player.getScoreboardName(), true, true),
                new HiveMindStateSyncPayload.MemberSummary(UUID.randomUUID(), "CartographerAlex", true, false),
                new HiveMindStateSyncPayload.MemberSummary(UUID.randomUUID(), "OfflineBuilderWithLongName", false, false)
            );
            List<HiveMindStateSyncPayload.MemberSummary> globalMembers = List.of(
                new HiveMindStateSyncPayload.MemberSummary(UUID.randomUUID(), "Player381", true, true),
                new HiveMindStateSyncPayload.MemberSummary(UUID.randomUUID(), "VeryLongGlobalMemberName", false, false)
            );
            List<HiveMindStateSyncPayload.HiveSummary> hives = List.of(
                new HiveMindStateSyncPayload.HiveSummary(
                    HiveMindData.DEFAULT_HIVE_ID,
                    "Overworld Hive (Global)",
                    HivePrivacyMode.OPEN,
                    "",
                    1,
                    2,
                    false,
                    false,
                    true,
                    globalMembers
                ),
                new HiveMindStateSyncPayload.HiveSummary(
                    currentHiveId,
                    "Johnson's Expeditionary Hive",
                    HivePrivacyMode.PASSWORD,
                    minecraft.player.getScoreboardName(),
                    2,
                    3,
                    true,
                    true,
                    true,
                    currentMembers
                ),
                new HiveMindStateSyncPayload.HiveSummary(
                    passwordHiveId,
                    "The Long-Named Architects Collective",
                    HivePrivacyMode.PASSWORD,
                    "ArchitectPrime",
                    4,
                    11,
                    true,
                    false,
                    true,
                    List.of()
                )
            );
            ClientHiveState.update(new HiveMindStateSyncPayload(
                currentHiveId,
                "Johnson's Expeditionary Hive",
                true,
                false,
                self,
                minecraft.player.getScoreboardName(),
                HivePrivacyMode.PASSWORD,
                true,
                true,
                true,
                true,
                true,
                true,
                false,
                true,
                true,
                true,
                "Overworld",
                DefaultHiveJoinMode.EVERYONE,
                "",
                HiveSettings.defaults().withAffinity(75),
                currentMembers,
                hives,
                List.of(new HiveMindStateSyncPayload.InviteSummary(
                    HiveMindData.TEAM_HIVE_PREFIX + "Explorers",
                    "Interdimensional Explorers",
                    "PortalKeeper"
                )),
                List.of(
                    new HiveMindStateSyncPayload.PlayerSummary(UUID.randomUUID(), "PotentialMemberWithLongName", "Solo"),
                    new HiveMindStateSyncPayload.PlayerSummary(UUID.randomUUID(), "SkyMiner", "Overworld Hive (Global)")
                ),
                List.of(new HiveMindStateSyncPayload.JoinRequestSummary(UUID.randomUUID(), "RequestingPlayer", "Solo")),
                List.of()
            ));
            minecraft.gui.setScreen(new HiveMindHubScreen(HiveMindHubScreen.Tab.HIVES, null));
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-01-hives");

        context.runOnClient(minecraft -> {
            if (minecraft.gui.screen() instanceof HiveMindHubScreen hub) {
                selectBrowserRow(hub, 3);
            }
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-01b-hives-password-selected");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindActiveGroupScreen(null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-02-my-hive");

        context.runOnClient(minecraft -> {
            if (minecraft.gui.screen() instanceof HiveMindHubScreen hub) {
                ContainerObjectSelectionList<?> list = findSelectionList(hub);
                list.setScrollAmount(Double.MAX_VALUE);
            }
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-02b-my-hive-requests");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindCreateHiveScreen(null, null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-03-create");

        context.runOnClient(minecraft -> {
            if (minecraft.gui.screen() instanceof HiveMindCreateHiveScreen screen) {
                CycleButton<?> privacyBtn = findCycleButtonByKey(screen, "hivemind.gui.privacy.label");
                privacyBtn.onPress(new KeyEvent(0, 0, 0));
            }
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-03b-create-password");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindManageHiveScreen(null, null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-04-manage");

        context.runOnClient(minecraft -> {
            if (minecraft.gui.screen() instanceof HiveMindManageHiveScreen screen) {
                Button disbandBtn = findButtonByKey(screen, "hivemind.gui.disband");
                disbandBtn.onPress(new KeyEvent(0, 0, 0));
            }
        });
        context.waitFor(minecraft -> minecraft.gui.screen() instanceof ConfirmScreen);
        context.waitTicks(2);
        takeShot(context, destination, "menu-04b-confirm-disband");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindInviteScreen(null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-05-invite");

        context.runOnClient(minecraft -> {
            HiveMindStateSyncPayload.HiveSummary target = ClientHiveState.getHiveSummary(passwordHiveId);
            if (target == null) {
                throw new AssertionError("Password-protected audit Hive missing");
            }
            minecraft.gui.setScreen(new HiveMindPasswordScreen(null, null, target));
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-06-password");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindInventorySlotsScreen(null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-07-slots");

        context.runOnClient(minecraft -> {
            if (minecraft.gui.screen() instanceof HiveMindInventorySlotsScreen screen) {
                Button hotbarPresetBtn = findButtonByKey(screen, "hivemind.slots.preset.hotbar");
                hotbarPresetBtn.onPress(new KeyEvent(0, 0, 0));
            }
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-07b-slots-custom");

        captureInWorldSettingsPages(context, destination);

        context.getInput().resizeWindow(COMPACT_WIDTH, COMPACT_HEIGHT);
        context.runOnClient(minecraft -> {
            minecraft.options.guiScale().set(2);
            minecraft.resizeGui();
            minecraft.gui.setScreen(new HiveMindHubScreen(HiveMindHubScreen.Tab.HIVES, null));
        });
        context.waitTicks(2);
        takeShot(context, destination, "menu-08-hives-compact");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindManageHiveScreen(null, null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-09-manage-compact");

        context.getInput().resizeWindow(DESKTOP_WIDTH, DESKTOP_HEIGHT);
        context.runOnClient(minecraft -> {
            minecraft.options.guiScale().set(2);
            minecraft.resizeGui();
            minecraft.gui.setScreen(null);
            ClientHiveState.reset();
        });
        context.waitTicks(2);
    }

    private static void runOnIntegratedServer(
        ClientGameTestContext context,
        java.util.function.Consumer<net.minecraft.server.MinecraftServer> task
    ) {
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean(false);
        context.runOnClient(minecraft -> {
            var server = minecraft.getSingleplayerServer();
            if (server == null) {
                throw new AssertionError("Integrated server is not running");
            }
            server.execute(() -> {
                try {
                    task.accept(server);
                } finally {
                    done.set(true);
                }
            });
        });
        context.waitFor(minecraft -> done.get());
    }

    private static void captureMultiplayerHudAndEffectsScreenshots(
        ClientGameTestContext context,
        TestSingleplayerContext singleplayer,
        Path destination
    ) {
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        boolean prevSyncEffects = HiveMindConfig.isSyncEffectsEnabled();
        AtomicReference<ServerPlayer[]> peersRef = new AtomicReference<>(new ServerPlayer[0]);

        runOnIntegratedServer(context, server -> {
            ServerLevel level = server.overworld();
            ServerPlayer local = server.getPlayerList().getPlayers().getFirst();
            local.teleportTo(0.5D, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0), 0.5D);
            local.setYRot(0.0F);
            local.setXRot(4.0F);
            local.setYHeadRot(0.0F);

            double baseX = local.getX();
            double baseY = local.getY();
            double baseZ = local.getZ();

            double aliceX = baseX - 1.3D;
            double aliceZ = baseZ + 3.6D;
            double aliceY = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(aliceX), Mth.floor(aliceZ));
            ServerPlayer peerAlice = HiveMindTestSupport.spawnTestPlayer(server, level, "PeerAlice");
            peerAlice.teleportTo(aliceX, aliceY, aliceZ);
            peerAlice.setYRot(180.0F);
            peerAlice.setYHeadRot(180.0F);
            peerAlice.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            peerAlice.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            peerAlice.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));

            double bobX = baseX + 1.3D;
            double bobZ = baseZ + 3.6D;
            double bobY = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(bobX), Mth.floor(bobZ));
            ServerPlayer peerBob = HiveMindTestSupport.spawnTestPlayer(server, level, "PeerBob");
            peerBob.teleportTo(bobX, bobY, bobZ);
            peerBob.setYRot(180.0F);
            peerBob.setYHeadRot(180.0F);
            peerBob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            peerBob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            peerBob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));

            ServerPlayer peerCaster = HiveMindTestSupport.spawnTestPlayer(server, level, "PeerCaster");
            peerCaster.teleportTo(baseX, baseY, baseZ - 6.0D);

            peersRef.set(new ServerPlayer[]{peerAlice, peerBob, peerCaster});
        });
        context.runOnClient(minecraft -> {
            if (minecraft.player != null) {
                minecraft.player.setYRot(0.0F);
                minecraft.player.setXRot(4.0F);
                minecraft.player.setYHeadRot(0.0F);
            }
        });
        context.waitTicks(6);

        try {
            // 1. Multi-player TAB overlay showing colored Hive bars and bond percentages
            String localName = context.computeOnClient(mc -> mc.player.getScoreboardName());
            singleplayer.getServer().runCommand("team add tabalpha");
            singleplayer.getServer().runCommand("team modify tabalpha color aqua");
            singleplayer.getServer().runCommand("team join tabalpha " + localName + " PeerAlice");
            singleplayer.getServer().runCommand("team add tabbravo");
            singleplayer.getServer().runCommand("team modify tabbravo color gold");
            singleplayer.getServer().runCommand("team join tabbravo PeerBob");
            singleplayer.getServer().runCommand("scoreboard objectives add hivemind_tab dummy \"Hive\"");
            singleplayer.getServer().runCommand("scoreboard objectives setdisplay list hivemind_tab");
            singleplayer.getServer().runCommand("scoreboard players set @a hivemind_tab 100");
            context.runOnClient(minecraft -> ClientBondState.update(new HiveMindBondSyncPayload(75, 60, 75)));
            context.getInput().holdKey(options -> options.keyPlayerList);
            try {
                context.waitTicks(4);
                takeShot(context, destination, "hud-02-tab-overlay");
            } finally {
                context.getInput().releaseKey(options -> options.keyPlayerList);
                singleplayer.getServer().runCommand("scoreboard objectives remove hivemind_tab");
                singleplayer.getServer().runCommand("team remove tabalpha");
                singleplayer.getServer().runCommand("team remove tabbravo");
            }
            context.waitTicks(2);

            // 2. Live HUD vitals feed (damage icons, overflow hearts, food gain, and air bubbles) with teammates in view
            context.runOnClient(minecraft -> {
                ClientHudFeedState.reset();
                ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("PeerAlice", DamageIconType.EXPLOSION, 7.0F));
                ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("PeerBob", DamageIconType.FALL, 12.0F));
                ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("PeerCarol", DamageIconType.LAVA, 9.0F));
                ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("PeerDave", DamageIconType.PROJECTILE, 4.0F));
                ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("PeerEve", DamageIconType.VOID, 24.0F));
                ClientHudFeedState.pushFood(new HiveMindFoodFeedPayload("PeerAlice", new ItemStack(Items.GOLDEN_APPLE), 4));
                ClientHudFeedState.pushFood(new HiveMindFoodFeedPayload("PeerBob", new ItemStack(Items.ROTTEN_FLESH), 0));
                ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("PeerCarol", 3));
            });
            context.waitFor(minecraft -> {
                var dmg = ClientHudFeedState.snapshotDamageEntries(minecraft.isPaused());
                var right = ClientHudFeedState.snapshotRightEntries(minecraft.isPaused());
                if (dmg.size() != 5 || right.size() != 3) {
                    return false;
                }
                for (int i = 0; i < dmg.size(); i++) {
                    if (dmg.get(i).alpha() < 0.99F || Math.abs(dmg.get(i).visualSlot() - i) > 0.02F) {
                        return false;
                    }
                }
                for (int i = 0; i < right.size(); i++) {
                    if (right.get(i).alpha() < 0.99F || Math.abs(right.get(i).visualSlot() - i) > 0.02F) {
                        return false;
                    }
                }
                return true;
            }, 200);
            context.waitTicks(2);
            takeShot(context, destination, "hud-03-vitals-feed");
            context.runOnClient(minecraft -> ClientHudFeedState.reset());

            // 3. Multi-player shared Translucency & Faint Glow at 50% affinity (PeerAlice translucent vs PeerBob opaque)
            singleplayer.getServer().runCommand("team add other_hive");
            singleplayer.getServer().runCommand("team join other_hive PeerBob");
            runOnIntegratedServer(context, server -> {
                HiveMindConfig.setSyncEffects(true);
                HiveMindConfig.setAffinityPercent(50);
                HiveMindManager.onConfigChanged(server);

                ServerPlayer[] peers = peersRef.get();
                peers[2].addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 400, 0));
                peers[2].addEffect(new MobEffectInstance(MobEffects.GLOWING, 400, 0));
                peers[2].updateDataBeforeSync();
                peers[0].updateDataBeforeSync();
                ServerPlayer local = server.getPlayerList().getPlayers().getFirst();
                local.updateDataBeforeSync();
            });
            context.waitFor(minecraft -> {
                ServerPlayer[] peers = peersRef.get();
                return peers.length >= 1 && ClientBondState.isPlayerTranslucent(peers[0].getUUID());
            }, 100);
            context.waitTicks(4);
            takeShot(context, destination, "effects-02-translucency-multiplayer");

            // 4. Shared partial-affinity replicated effects shown inside player InventoryScreen at 60% affinity
            runOnIntegratedServer(context, server -> {
                ServerPlayer[] peers = peersRef.get();
                ServerPlayer local = server.getPlayerList().getPlayers().getFirst();
                local.removeAllEffects();
                peers[0].removeAllEffects();
                peers[2].removeAllEffects();

                HiveMindConfig.setSyncEffects(true);
                HiveMindConfig.setAffinityPercent(60);
                HiveMindManager.onConfigChanged(server);

                peers[2].addEffect(new MobEffectInstance(MobEffects.SPEED, 600, 1));
                peers[2].addEffect(new MobEffectInstance(MobEffects.STRENGTH, 600, 0));
                peers[2].addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 600, 0));
                peers[2].addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0));
                peers[2].addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 600, 0));
                peers[2].addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 600, 0));
                peers[2].updateDataBeforeSync();
                local.updateDataBeforeSync();
            });
            context.waitFor(minecraft ->
                minecraft.player != null
                    && minecraft.player.hasEffect(HiveMindMobEffects.TRANSLUCENCY)
                    && minecraft.player.hasEffect(HiveMindMobEffects.FAST_WALKING)
            , 100);
            context.runOnClient(minecraft -> {
                if (minecraft.player != null) {
                    minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
                }
            });
            context.waitFor(minecraft -> minecraft.gui.screen() instanceof InventoryScreen);
            context.waitTicks(3);
            takeShot(context, destination, "effects-01-inventory-partial");
        } finally {
            context.runOnClient(minecraft -> {
                minecraft.gui.setScreen(null);
                ClientHudFeedState.reset();
                ClientBondState.reset();
            });
            singleplayer.getServer().runCommand("team remove other_hive");
            runOnIntegratedServer(context, server -> {
                ServerPlayer local = server.getPlayerList().getPlayers().getFirst();
                local.removeAllEffects();
                HiveMindTestSupport.cleanupPlayers(server, peersRef.get());
                local.getInventory().clearContent();
                HiveMindConfig.setAffinityPercent(prevAffinity);
                HiveMindConfig.setSyncEffects(prevSyncEffects);
                HiveMindManager.onConfigChanged(server);
            });
            context.waitTicks(2);
        }
    }

    private static void captureInWorldSettingsPages(ClientGameTestContext context, Path destination) {
        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindSettingsHubScreen(null)));
        context.waitFor(minecraft -> minecraft.gui.screen() instanceof HiveMindHubScreen);
        context.waitTicks(2);

        String[][] pages = {
            {"hivemind.settings.page.general", "settings-01-general-access", "settings-01b-general-access-bottom"},
            {"hivemind.settings.page.sharing", "settings-02-inventory-xp", "settings-02b-inventory-xp-bottom"},
            {"hivemind.settings.page.survival", "settings-03-combat-death", "settings-03b-combat-death-bottom"},
            {"hivemind.settings.page.world", "settings-04-world-affinity", "settings-04b-world-affinity-bottom"}
        };

        for (String[] page : pages) {
            String key = page[0];
            String topShot = page[1];
            String bottomShot = page[2];

            context.runOnClient(minecraft -> {
                if (minecraft.gui.screen() instanceof HiveMindHubScreen hub) {
                    Button pageBtn = findButtonByKey(hub, key);
                    pageBtn.onPress(new KeyEvent(0, 0, 0));
                }
            });
            context.waitTicks(2);

            AtomicReference<Double> maxScrollRef = new AtomicReference<>(0.0);
            context.runOnClient(minecraft -> {
                if (minecraft.gui.screen() instanceof HiveMindHubScreen hub) {
                    ContainerObjectSelectionList<?> list = findSettingsList(hub);
                    list.setScrollAmount(0.0);
                    maxScrollRef.set((double) list.maxScrollAmount());
                }
            });
            context.waitTicks(2);
            takeShot(context, destination, topShot);

            if (maxScrollRef.get() > 8.0) {
                context.runOnClient(minecraft -> {
                    if (minecraft.gui.screen() instanceof HiveMindHubScreen hub) {
                        ContainerObjectSelectionList<?> list = findSettingsList(hub);
                        list.setScrollAmount(Double.MAX_VALUE);
                    }
                });
                context.waitTicks(2);
                takeShot(context, destination, bottomShot);
            }
        }
    }

    private static void selectBrowserRow(HiveMindHubScreen hub, int rowIndex) {
        ContainerObjectSelectionList<?> browserList = findSelectionList(hub);
        if (rowIndex < 0 || rowIndex >= browserList.children().size()) {
            throw new AssertionError("Browser row index out of range: " + rowIndex + " (size=" + browserList.children().size() + ")");
        }
        Object entry = browserList.children().get(rowIndex);
        if (entry instanceof ContainerEventHandler handler) {
            for (var child : handler.children()) {
                if (child instanceof AbstractButton button) {
                    button.onPress(new KeyEvent(0, 0, 0));
                    return;
                }
            }
        }
        throw new AssertionError("Selectable button not found in browser row " + rowIndex);
    }

    private static ContainerObjectSelectionList<?> findSelectionList(Screen screen) {
        for (var child : screen.children()) {
            if (child instanceof ContainerObjectSelectionList<?> list) {
                return list;
            }
        }
        throw new AssertionError("Selection list not found in " + screen.getClass().getSimpleName());
    }

    private static Button findButtonByKey(Screen screen, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        for (var child : screen.children()) {
            if (child instanceof Button button) {
                String text = button.getMessage().getString();
                if (label.equals(text) || (text.endsWith("...") && label.startsWith(text.substring(0, text.length() - 3)))) {
                    return button;
                }
            }
        }
        throw new AssertionError("Button not found for key " + translationKey);
    }

    private static CycleButton<?> findCycleButtonByKey(Screen screen, String translationKey) {
        String label = Component.translatable(translationKey).getString();
        String prefix = label.contains(":") ? label.substring(0, label.indexOf(':')) : label;
        for (var child : screen.children()) {
            if (child instanceof CycleButton<?> cycle && cycle.getMessage().getString().startsWith(prefix)) {
                return cycle;
            }
        }
        throw new AssertionError("CycleButton not found for key " + translationKey);
    }

    private static void captureToastCard(
        ClientGameTestContext context,
        Path destination,
        String fileName,
        ClientOnboardingToastController.ToastSpec spec,
        float progress
    ) {
        context.runOnClient(minecraft -> ClientOnboardingToastController.showCardImmediateForTest(minecraft, spec, progress));
        context.waitTicks(16);
        takeShot(context, destination, fileName);
    }

    private static void takeShot(ClientGameTestContext context, Path destination, String name) {
        context.takeScreenshot(
            TestScreenshotOptions.of(name)
                .disableCounterPrefix()
                .withDestinationDir(destination)
        );
    }

    private static ContainerObjectSelectionList<?> findSettingsList(HiveMindHubScreen screen) {
        for (var child : screen.children()) {
            if (child instanceof ContainerObjectSelectionList<?> list) {
                return list;
            }
        }
        throw new AssertionError("Settings list not found in HiveMindHubScreen");
    }

    private static String toPlainString(FormattedCharSequence sequence) {
        StringBuilder sb = new StringBuilder();
        sequence.accept((index, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        return sb.toString();
    }
}
