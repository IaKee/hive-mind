package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.iakee.hivemind.client.ClientHiveState;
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
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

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
                HiveSettings.defaults(),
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

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindActiveGroupScreen(null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-02-my-hive");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindCreateHiveScreen(null, null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-03-create");

        context.runOnClient(minecraft -> minecraft.gui.setScreen(new HiveMindManageHiveScreen(null, null)));
        context.waitTicks(2);
        takeShot(context, destination, "menu-04-manage");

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
