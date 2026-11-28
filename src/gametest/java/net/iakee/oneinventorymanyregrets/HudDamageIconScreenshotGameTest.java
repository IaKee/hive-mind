package net.iakee.oneinventorymanyregrets;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.iakee.oneinventorymanyregrets.client.ClientHudFeedState;
import net.iakee.oneinventorymanyregrets.network.DamageIconType;
import net.iakee.oneinventorymanyregrets.network.OIMRDamageFeedPayload;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Opt-in visual capture of the HUD damage feed at each GUI scale.
 *
 * <p>Runs only when {@code OIMR_HUD_SCREENSHOTS_DIR} is set; it then writes one
 * screenshot per (GUI scale, batch of five damage icons) into that directory.
 * It asserts nothing about pixels, so it is safe to leave in the suite.
 */
public final class HudDamageIconScreenshotGameTest implements FabricClientGameTest {
    private static final String OUTPUT_ENV = "OIMR_HUD_SCREENSHOTS_DIR";
    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1080;
    private static final int[] GUI_SCALES = {1, 2, 3, 4};
    private static final float DAMAGE_AMOUNT = 3.0F;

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

        context.getInput().resizeWindow(WIDTH, HEIGHT);
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getConnection().waitForChunksDownload();
            singleplayer.getServer().runCommand("gamemode survival @a");
            singleplayer.getServer().runCommand("time set noon");
            singleplayer.getServer().runCommand("weather clear");
            context.runOnClient(minecraft -> minecraft.options.pauseOnLostFocus = false);
            context.waitTicks(20);

            DamageIconType[] icons = DamageIconType.values();
            for (int scale : GUI_SCALES) {
                context.runOnClient(minecraft -> {
                    minecraft.options.guiScale().set(scale);
                    minecraft.resizeGui();
                });
                context.waitTicks(2);

                for (int start = 0, batch = 1; start < icons.length; start += ClientHudFeedState.MAX_VISIBLE_ENTRIES, batch++) {
                    List<DamageIconType> slice = List.of(icons).subList(
                        start, Math.min(icons.length, start + ClientHudFeedState.MAX_VISIBLE_ENTRIES));
                    context.runOnClient(minecraft -> {
                        ClientHudFeedState.reset();
                        for (DamageIconType icon : slice) {
                            ClientHudFeedState.pushDamage(new OIMRDamageFeedPayload(
                                icon.name().toLowerCase(java.util.Locale.ROOT), icon, DAMAGE_AMOUNT));
                        }
                    });
                    context.waitFor(minecraft -> {
                        var entries = ClientHudFeedState.snapshotDamageEntries(minecraft.isPaused());
                        if (entries.size() != slice.size()) {
                            return false;
                        }
                        for (int i = 0; i < entries.size(); i++) {
                            var entry = entries.get(i);
                            if (entry.alpha() < 0.99F || Math.abs(entry.visualSlot() - i) > 0.02F) {
                                return false;
                            }
                        }
                        return true;
                    }, 200);
                    context.waitTicks(2);
                    context.takeScreenshot(TestScreenshotOptions.of("hud-gui" + scale + "-batch" + batch)
                        .disableCounterPrefix()
                        .withDestinationDir(destination));
                }
            }
            context.runOnClient(minecraft -> ClientHudFeedState.reset());
        }
        context.restoreDefaultGameOptions();
    }
}
