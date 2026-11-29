package net.iakee.hivemind;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientUnderwaterState;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindAirFeedPayload;
import net.iakee.hivemind.network.HiveMindBondSyncPayload;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindFoodFeedPayload;
import net.iakee.hivemind.network.HiveMindUnderwaterSyncPayload;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.UnderLiquidAmbientSoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Automated Client GameTests covering live HUD killfeed rendering, TAB overlay states,
 * pause-time freeze, and shared underwater audio/vision transitions (BL-013 / TD-004).
 */
public final class HudTabAndAudioClientGameTest implements FabricClientGameTest {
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
            throw new AssertionError("Failed to snapshot config before HUD/TAB/Audio client gametest", e);
        }

        try {
            HiveMindConfig.resetToDefaults();
            context.getInput().resizeWindow(1280, 720);

            try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
                singleplayer.getConnection().waitForChunksDownload();
                singleplayer.getServer().runCommand("gamemode survival @a");
                singleplayer.getServer().runCommand("time set noon");
                singleplayer.getServer().runCommand("weather clear");
                singleplayer.getServer().runCommand("bossbar add hivemind:test_boss \"Test Boss\"");
                singleplayer.getServer().runCommand("bossbar set hivemind:test_boss players @a");
                singleplayer.getServer().runCommand("scoreboard objectives add hivemind_test dummy \"Board\"");
                singleplayer.getServer().runCommand("scoreboard objectives setdisplay sidebar hivemind_test");
                singleplayer.getServer().runCommand("scoreboard players set @a hivemind_test 42");
                context.runOnClient(mc -> {
                    mc.options.pauseOnLostFocus = false;
                    mc.player.addEffect(new MobEffectInstance(MobEffects.SPEED, 400, 0));
                });
                context.waitTicks(2);

                // 1. Live HUD killfeed rendering across damage types, overflow (>10 hearts), 5-row cap, food, air, and scales
                exerciseHudFeedAtResolutionAndScale(context, 1280, 720, 2);
                exerciseHudFeedAtResolutionAndScale(context, 1280, 720, 3);
                exerciseHudFeedAtResolutionAndScale(context, 640, 360, 1);

                // 2. Verify HUD feed pauses cleanly when PauseScreen is open
                context.runOnClient(mc -> {
                    ClientHudFeedState.reset();
                    ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("PeerPause", DamageIconType.EXPLOSION, 7.0F));
                    ClientHudFeedState.pushFood(new HiveMindFoodFeedPayload("PeerPause", new ItemStack(Items.COOKED_BEEF), 8));
                    ClientHudFeedState.snapshotDamageEntries(false);
                    ClientHudFeedState.snapshotRightEntries(false);
                    mc.gui.setScreen(new PauseScreen(true));
                });
                context.waitTicks(4);
                context.runOnClient(mc -> {
                    if (ClientHudFeedState.snapshotDamageEntries(true).size() != 1
                        || ClientHudFeedState.snapshotRightEntries(true).size() != 1) {
                        throw new AssertionError("HUD feed entries must remain frozen while paused");
                    }
                    mc.gui.setScreen(null);
                    ClientHudFeedState.reset();
                });

                // 3. Live TAB overlay rendering across 0%, 50%, 100% canonical, >100% hunger, team colors, list score & spectator
                singleplayer.getServer().runCommand("scoreboard objectives setdisplay list hivemind_test");
                singleplayer.getServer().runCommand("team add tabred");
                singleplayer.getServer().runCommand("team modify tabred color red");
                singleplayer.getServer().runCommand("team join tabred @a");
                exerciseTabOverlayVariants(context, 1280, 720, 2);

                singleplayer.getServer().runCommand("team add tabfallback");
                singleplayer.getServer().runCommand("team join tabfallback @a");
                singleplayer.getServer().runCommand("gamemode spectator @a");
                exerciseTabOverlayVariants(context, 640, 360, 1);

                singleplayer.getServer().runCommand("team leave @a");
                singleplayer.getServer().runCommand("gamemode survival @a");
                context.waitTicks(2);

                // 4. Shared underwater audio & water vision lifecycle while local player stands on dry land
                List<Identifier> playedSounds = new CopyOnWriteArrayList<>();
                List<UnderLiquidAmbientSoundInstance> loopInstances = new CopyOnWriteArrayList<>();
                SoundEventListener listener = (SoundInstance sound, WeighedSoundEvents accessor, float range) -> {
                    playedSounds.add(sound.getIdentifier());
                    if (sound instanceof UnderLiquidAmbientSoundInstance loop) {
                        loopInstances.add(loop);
                    }
                };
                context.runOnClient(mc -> mc.getSoundManager().addListener(listener));
                try {
                    context.runOnClient(mc -> {
                        ClientBondState.reset();
                        ClientBondState.update(new HiveMindBondSyncPayload(100, 100, 100));
                        ClientBondState.updateUnderwater(new HiveMindUnderwaterSyncPayload(true, true));
                        if (!ClientUnderwaterState.shouldApplySharedUnderwater(mc.player)
                            || !ClientUnderwaterState.isUnderwaterAudioActive(mc.player)) {
                            throw new AssertionError("Shared underwater state must activate for dry survival player when synced");
                        }
                    });
                    context.waitTicks(4);

                    context.runOnClient(mc -> {
                        Identifier enterId = SoundEvents.AMBIENT_UNDERWATER_ENTER.location();
                        Identifier loopId = SoundEvents.AMBIENT_UNDERWATER_LOOP.location();
                        if (!playedSounds.contains(enterId) || !playedSounds.contains(loopId)) {
                            throw new AssertionError(
                                "Expected AMBIENT_UNDERWATER_ENTER and LOOP when shared underwater activates; got " + playedSounds
                            );
                        }
                        if (loopInstances.isEmpty() || !mc.getSoundManager().isActive(loopInstances.getLast())) {
                            throw new AssertionError("Shared underwater loop SoundInstance must be active in SoundManager");
                        }
                        if (mc.player.getWaterVision() <= 0.0F) {
                            throw new AssertionError("LocalPlayer water vision must advance while shared underwater is active");
                        }
                        // Toggle underwaterMuffle OFF -> loop must fade out/stop and EXIT sound must play
                        playedSounds.clear();
                        ClientBondState.updateUnderwater(new HiveMindUnderwaterSyncPayload(false, true));
                    });
                    context.waitFor(mc ->
                        playedSounds.contains(SoundEvents.AMBIENT_UNDERWATER_EXIT.location())
                            && (loopInstances.isEmpty() || !mc.getSoundManager().isActive(loopInstances.getLast())),
                        40
                    );

                    context.runOnClient(mc -> {
                        if (ClientUnderwaterState.shouldApplySharedUnderwater(mc.player)
                            || ClientUnderwaterState.isUnderwaterAudioActive(mc.player)) {
                            throw new AssertionError("Shared underwater state must deactivate when underwaterMuffle is disabled");
                        }
                        Identifier exitId = SoundEvents.AMBIENT_UNDERWATER_EXIT.location();
                        if (!playedSounds.contains(exitId)) {
                            throw new AssertionError("Expected AMBIENT_UNDERWATER_EXIT when underwaterMuffle is turned off; got " + playedSounds);
                        }
                        if (!loopInstances.isEmpty() && mc.getSoundManager().isActive(loopInstances.getLast())) {
                            throw new AssertionError("Shared underwater loop must stop after underwaterMuffle is turned off");
                        }
                    });

                    // Verify Spectator mode never triggers shared underwater audio even when hiveUnderwater=true
                    singleplayer.getServer().runCommand("gamemode spectator @a");
                    context.waitTicks(2);
                    context.runOnClient(mc -> {
                        if (mc.player.gameMode() != GameType.SPECTATOR) {
                            throw new AssertionError("Expected local player to be in Spectator mode");
                        }
                        ClientBondState.updateUnderwater(new HiveMindUnderwaterSyncPayload(true, true));
                        if (ClientUnderwaterState.shouldApplySharedUnderwater(mc.player)
                            || ClientUnderwaterState.isUnderwaterAudioActive(mc.player)) {
                            throw new AssertionError("Spectator player must never activate shared underwater state");
                        }
                    });
                } finally {
                    context.runOnClient(mc -> mc.getSoundManager().removeListener(listener));
                }

                context.runOnClient(mc -> {
                    ClientBondState.reset();
                    ClientHudFeedState.reset();
                    mc.options.guiScale().set(0);
                    mc.resizeGui();
                });
            }
            context.restoreDefaultGameOptions();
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

    private static void exerciseHudFeedAtResolutionAndScale(
        ClientGameTestContext context,
        int width,
        int height,
        int guiScale
    ) {
        context.getInput().resizeWindow(width, height);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(guiScale);
            mc.resizeGui();
            ClientHudFeedState.reset();

            // Push >5 damage entries including half-heart (0.5F) and >10-heart overflow (24.0F)
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("LongPlayerNameOne", DamageIconType.MELEE, 0.5F));
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("LongPlayerNameTwo", DamageIconType.PROJECTILE, 4.0F));
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Alice", DamageIconType.LAVA, 9.0F));
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Bob", DamageIconType.FALL, 12.0F));
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Carol", DamageIconType.VOID, 24.0F));
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Dave", DamageIconType.STARVE, 2.0F));

            // Push right-side food (+0 and +4) and air drain (-3)
            ClientHudFeedState.pushFood(new HiveMindFoodFeedPayload("Alice", new ItemStack(Items.GOLDEN_APPLE), 4));
            ClientHudFeedState.pushFood(new HiveMindFoodFeedPayload("Bob", new ItemStack(Items.ROTTEN_FLESH), 0));
            ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("Carol", 3));

            // Also open ChatScreen briefly so HUD renders behind chat without clipping/exception
            mc.gui.setScreen(new ChatScreen("", false));
        });
        context.waitTicks(2);
        context.runOnClient(mc -> {
            mc.gui.setScreen(null);
            ClientHudFeedState.reset();
        });
    }

    private static void exerciseTabOverlayVariants(
        ClientGameTestContext context,
        int width,
        int height,
        int guiScale
    ) {
        context.getInput().resizeWindow(width, height);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(guiScale);
            mc.resizeGui();
        });
        context.getInput().holdKey(options -> options.keyPlayerList);
        try {
            List<HiveMindBondSyncPayload> bondCases = List.of(
                new HiveMindBondSyncPayload(100, 100, 100),
                new HiveMindBondSyncPayload(50, 50, 50),
                new HiveMindBondSyncPayload(0, 0, 0),
                new HiveMindBondSyncPayload(150, 75, 100)
            );
            for (HiveMindBondSyncPayload payload : bondCases) {
                context.runOnClient(mc -> ClientBondState.update(payload));
                context.waitTicks(2);
            }
        } finally {
            context.getInput().releaseKey(options -> options.keyPlayerList);
        }
    }
}
