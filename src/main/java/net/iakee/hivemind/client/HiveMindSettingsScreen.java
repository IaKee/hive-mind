package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * In-game and title-screen settings UI for Hive Mind.
 */
@Environment(EnvType.CLIENT)
public class HiveMindSettingsScreen extends OptionsSubScreen {
    private static final Component TITLE = Component.translatable("hivemind.settings.title");
    private static final float SLIDER_MAX_WEIGHT = 5.0F;
    private static final DecimalFormat NUMBER_FORMAT = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.US));

    private MultiLineTextWidget affinityDamageIndicator;
    private CycleButton<Boolean> mainHandButton;
    private CycleButton<Boolean> wipeCreativeButton;
    private CycleButton<HiveMindConfig.MobSoundFilter> mobSoundFilterButton;
    private MobSoundVolumeSlider mobSoundVolumeSlider;

    public HiveMindSettingsScreen(Screen lastScreen, Options options) {
        super(lastScreen, options, TITLE);
    }

    @Override
    protected void addOptions() {
        // Section 1: General & Onboarding
        this.list.addHeader(Component.translatable("hivemind.settings.section.general"));

        this.list.addBig(
            bigToggle(
                "hivemind.settings.visitor_toasts",
                "hivemind.settings.visitor_toasts.tooltip",
                HiveMindConfig.isVisitorTutorialToastsEnabled(),
                HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS
            )
        );

        // Section 2: Synced Inventory & Equipment
        this.list.addHeader(Component.translatable("hivemind.settings.section.slots"));

        MultiLineTextWidget dupWarning = new MultiLineTextWidget(
            Component.translatable("hivemind.settings.slots_duplication_warning").withStyle(ChatFormatting.GRAY),
            this.font
        ).setMaxWidth(310).setCentered(true);
        dupWarning.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.slots_duplication_warning.tooltip")));
        this.list.addBig(dupWarning);

        boolean hotbarSynced = HiveMindConfig.isSyncHotbarEnabled();
        CycleButton<Boolean> hotbarButton = CycleButton.onOffBuilder(hotbarSynced)
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.sync_hotbar.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.sync_hotbar"),
                (button, value) -> {
                    applyBooleanSetting(HiveMindConfig.KEY_SYNC_HOTBAR, value);
                    updateMainHandButtonState(value);
                }
            );
        this.list.addBig(hotbarButton);

        this.mainHandButton = CycleButton.onOffBuilder(hotbarSynced || HiveMindConfig.isSyncMainHandEnabled())
            .create(
                0,
                0,
                150,
                20,
                Component.translatable("hivemind.settings.sync_main_hand"),
                (button, value) -> applyBooleanSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, value)
            );
        updateMainHandButtonState(hotbarSynced);

        CycleButton<Boolean> offHandButton = smallToggle(
            "hivemind.settings.sync_off_hand",
            "hivemind.settings.sync_off_hand.tooltip",
            HiveMindConfig.isSyncOffHandEnabled(),
            HiveMindConfig.KEY_SYNC_OFF_HAND
        );
        this.list.addSmall(this.mainHandButton, offHandButton);

        this.list.addSmall(
            smallToggle("hivemind.settings.sync_helmet", "hivemind.settings.sync_helmet.tooltip", HiveMindConfig.isSyncHelmetEnabled(), HiveMindConfig.KEY_SYNC_HELMET),
            smallToggle("hivemind.settings.sync_chestplate", "hivemind.settings.sync_chestplate.tooltip", HiveMindConfig.isSyncChestplateEnabled(), HiveMindConfig.KEY_SYNC_CHESTPLATE)
        );
        this.list.addSmall(
            smallToggle("hivemind.settings.sync_leggings", "hivemind.settings.sync_leggings.tooltip", HiveMindConfig.isSyncLeggingsEnabled(), HiveMindConfig.KEY_SYNC_LEGGINGS),
            smallToggle("hivemind.settings.sync_boots", "hivemind.settings.sync_boots.tooltip", HiveMindConfig.isSyncBootsEnabled(), HiveMindConfig.KEY_SYNC_BOOTS)
        );

        // Section 3: Progression & Sync
        this.list.addHeader(Component.translatable("hivemind.settings.section.progression"));

        WeightSlider hungerSlider = new WeightSlider(
            150,
            20,
            "hivemind.settings.hunger_weight",
            HiveMindConfig.getHungerWeight(),
            HiveMindConfig::setHungerWeight
        );
        hungerSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.hunger_weight.tooltip")));

        WeightSlider xpSlider = new WeightSlider(
            150,
            20,
            "hivemind.settings.xp_weight",
            HiveMindConfig.getXpWeight(),
            HiveMindConfig::setXpWeight
        );
        xpSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.xp_weight.tooltip")));
        this.list.addSmall(hungerSlider, xpSlider);

        this.list.addBig(
            bigToggle(
                "hivemind.settings.sync_advancements",
                "hivemind.settings.sync_advancements.tooltip",
                HiveMindConfig.isSyncAdvancementsEnabled(),
                HiveMindConfig.KEY_SYNC_ADVANCEMENTS
            )
        );

        boolean isHostMenu = this.minecraft == null
            || this.minecraft.level == null
            || this.minecraft.getSingleplayerServer() != null;
        if (isHostMenu) {
            this.list.addBig(
                bigToggle(
                    "hivemind.settings.sync_effects",
                    "hivemind.settings.sync_effects.tooltip",
                    HiveMindConfig.isSyncEffectsEnabled(),
                    HiveMindConfig.KEY_SYNC_EFFECTS
                )
            );
        }

        // Section 4: Combat & Scaling
        this.list.addHeader(Component.translatable("hivemind.settings.section.combat"));

        this.list.addBig(
            bigToggle("hivemind.settings.shared_knockback", "hivemind.settings.shared_knockback.tooltip", HiveMindConfig.isSharedKnockbackEnabled(), HiveMindConfig.KEY_SHARED_KNOCKBACK)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.friendly_pets", "hivemind.settings.friendly_pets.tooltip", HiveMindConfig.isFriendlyPetsEnabled(), HiveMindConfig.KEY_FRIENDLY_PETS)
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.lava_damage_mode",
                "hivemind.settings.lava_damage_mode.tooltip",
                HiveMindConfig.getLavaDamageMode(),
                HiveMindConfig::setLavaDamageMode
            )
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.dot_damage_mode",
                "hivemind.settings.dot_damage_mode.tooltip",
                HiveMindConfig.getDotDamageMode(),
                HiveMindConfig::setDotDamageMode
            )
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.underwater_breath_mode",
                "hivemind.settings.underwater_breath_mode.tooltip",
                HiveMindConfig.getUnderwaterBreathMode(),
                HiveMindConfig::setUnderwaterBreathMode
            )
        );

        // Section 5: Death Rules
        this.list.addHeader(Component.translatable("hivemind.settings.section.death"));

        boolean excludeCreative = HiveMindConfig.isExcludeCreativeFromDeathEnabled();
        CycleButton<Boolean> excludeCreativeButton = CycleButton.onOffBuilder(excludeCreative)
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.exclude_creative.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.exclude_creative"),
                (button, value) -> {
                    applyBooleanSetting(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, value);
                    if (this.wipeCreativeButton != null) {
                        this.wipeCreativeButton.active = value;
                    }
                }
            );
        this.list.addBig(excludeCreativeButton);

        this.wipeCreativeButton = bigToggle(
            "hivemind.settings.wipe_creative",
            "hivemind.settings.wipe_creative.tooltip",
            HiveMindConfig.isWipeCreativeInventoryOnDeathEnabled(),
            HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH
        );
        this.wipeCreativeButton.active = excludeCreative;
        this.list.addBig(this.wipeCreativeButton);

        this.list.addBig(
            bigToggle("hivemind.settings.random_death_loot", "hivemind.settings.random_death_loot.tooltip", HiveMindConfig.isRandomDeathLootEnabled(), HiveMindConfig.KEY_RANDOM_DEATH_LOOT)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.comunism", "hivemind.settings.comunism.tooltip", HiveMindConfig.isComunismEnabled(), HiveMindConfig.KEY_COMUNISM)
        );

        // Section 6: Teleport & Audio
        this.list.addHeader(Component.translatable("hivemind.settings.section.world_audio"));

        this.list.addBig(
            bigToggle("hivemind.settings.shared_ender_pearl", "hivemind.settings.shared_ender_pearl.tooltip", HiveMindConfig.isSharedEnderPearlEnabled(), HiveMindConfig.KEY_SHARED_ENDER_PEARL)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.shared_portals", "hivemind.settings.shared_portals.tooltip", HiveMindConfig.isSharedPortalsEnabled(), HiveMindConfig.KEY_SHARED_PORTALS)
        );

        boolean sharedMobSounds = HiveMindConfig.isSharedMobSoundsEnabled();
        HiveMindConfig.MobSoundFilter initialMobSoundFilter = HiveMindConfig.getSharedMobSoundFilter();
        CycleButton<Boolean> sharedMobSoundsButton = CycleButton.onOffBuilder(sharedMobSounds)
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sounds.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.shared_mob_sounds"),
                (button, value) -> {
                    applyBooleanSetting(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, value);
                    HiveMindConfig.MobSoundFilter currentFilter = this.mobSoundFilterButton != null
                        ? this.mobSoundFilterButton.getValue()
                        : HiveMindConfig.getSharedMobSoundFilter();
                    updateMobSoundControlsState(value, currentFilter);
                }
            );
        this.list.addBig(sharedMobSoundsButton);

        this.mobSoundFilterButton = CycleButton.<HiveMindConfig.MobSoundFilter>builder(
                value -> Component.translatable(value.translationKey()),
                initialMobSoundFilter
            )
            .withValues(HiveMindConfig.MobSoundFilter.values())
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sound_filter.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.shared_mob_sound_filter"),
                (button, value) -> {
                    applySetting(() -> HiveMindConfig.setSharedMobSoundFilter(value));
                    updateMobSoundControlsState(sharedMobSoundsButton.getValue(), value);
                }
            );
        this.list.addBig(this.mobSoundFilterButton);

        this.mobSoundVolumeSlider = new MobSoundVolumeSlider(310, 20, HiveMindConfig.getSharedMobSoundVolumePercent());
        this.mobSoundVolumeSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sound_volume.tooltip")));
        this.list.addBig(this.mobSoundVolumeSlider);

        updateMobSoundControlsState(sharedMobSounds, initialMobSoundFilter);

        this.list.addBig(
            bigToggle("hivemind.settings.underwater_muffle", "hivemind.settings.underwater_muffle.tooltip", HiveMindConfig.isUnderwaterMuffleEnabled(), HiveMindConfig.KEY_UNDERWATER_MUFFLE)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.shared_cave_sounds", "hivemind.settings.shared_cave_sounds.tooltip", HiveMindConfig.isSharedCaveSoundsEnabled(), HiveMindConfig.KEY_SHARED_CAVE_SOUNDS)
        );

        // Section 7: Affinity (Experimental)
        this.list.addHeader(Component.translatable("hivemind.settings.section.affinity_experimental"));

        MultiLineTextWidget experimentalNotice = new MultiLineTextWidget(
            Component.translatable("hivemind.settings.affinity.experimental_notice").withStyle(ChatFormatting.YELLOW),
            this.font
        ).setMaxWidth(310).setCentered(true);
        experimentalNotice.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.experimental_notice.tooltip")));
        this.list.addBig(experimentalNotice);

        AffinitySlider affinitySlider = new AffinitySlider(310, 20, HiveMindConfig.getAffinityPercent());
        affinitySlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.tooltip")));
        this.list.addBig(affinitySlider);

        this.affinityDamageIndicator = new MultiLineTextWidget(
            buildAffinityHeartIndicatorText(HiveMindConfig.getAffinityPercent()),
            this.font
        ).setMaxWidth(310).setCentered(true);
        this.affinityDamageIndicator.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.heart_indicator.tooltip")));
        this.list.addBig(this.affinityDamageIndicator);
    }

    @Override
    protected void addFooter() {
        LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
        footer.addChild(
            Button.builder(Component.translatable("hivemind.settings.reset"), button ->
                applyServerOrLocal(
                    (server, host) -> HiveMindManager.resetConfigToDefaults(server, host),
                    HiveMindConfig::resetToDefaults,
                    () -> {
                        if (this.minecraft != null && this.minecraft.gui.screen() == this) {
                            this.rebuildWidgets();
                        }
                    }
                )
            ).width(150).build()
        );
        footer.addChild(
            Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
                .width(150)
                .build()
        );
    }

    private void updateMainHandButtonState(boolean hotbarSynced) {
        if (this.mainHandButton == null) {
            return;
        }
        if (hotbarSynced) {
            this.mainHandButton.setValue(true);
            this.mainHandButton.active = false;
            this.mainHandButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.sync_main_hand.coupled_tooltip")));
        } else {
            this.mainHandButton.setValue(HiveMindConfig.isSyncMainHandEnabled());
            this.mainHandButton.active = true;
            this.mainHandButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.sync_main_hand.tooltip")));
        }
    }

    private CycleButton<Boolean> bigToggle(
        String labelKey,
        String tooltipKey,
        boolean initialValue,
        String configKey
    ) {
        return toggleButton(310, labelKey, tooltipKey, initialValue, configKey);
    }

    private CycleButton<Boolean> smallToggle(
        String labelKey,
        String tooltipKey,
        boolean initialValue,
        String configKey
    ) {
        return toggleButton(150, labelKey, tooltipKey, initialValue, configKey);
    }

    private CycleButton<Boolean> toggleButton(
        int width,
        String labelKey,
        String tooltipKey,
        boolean initialValue,
        String configKey
    ) {
        return CycleButton.onOffBuilder(initialValue)
            .withTooltip(v -> Tooltip.create(Component.translatable(tooltipKey)))
            .create(
                0,
                0,
                width,
                20,
                Component.translatable(labelKey),
                (button, value) -> applyBooleanSetting(configKey, value)
            );
    }

    private CycleButton<HiveMindConfig.MultiMemberScalingMode> bigScalingModeCycle(
        String labelKey,
        String tooltipKey,
        HiveMindConfig.MultiMemberScalingMode initialValue,
        Function<HiveMindConfig.MultiMemberScalingMode, Boolean> setter
    ) {
        return CycleButton.<HiveMindConfig.MultiMemberScalingMode>builder(
                value -> Component.translatable(value.translationKey()),
                initialValue
            )
            .withValues(HiveMindConfig.MultiMemberScalingMode.values())
            .withTooltip(v -> Tooltip.create(Component.translatable(tooltipKey)))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable(labelKey),
                (button, value) -> applySetting(() -> setter.apply(value))
            );
    }

    private void applyBooleanSetting(String key, boolean enabled) {
        applyServerOrLocal(
            (server, host) -> HiveMindManager.applyBooleanSetting(server, host, key, enabled),
            () -> HiveMindConfig.setBooleanSettingWithTransition(key, enabled, null),
            null
        );
    }

    private void applySetting(BooleanSupplier action) {
        applyServerOrLocal((server, host) -> {
            boolean persisted = action.getAsBoolean();
            HiveMindManager.onConfigChanged(server);
            return persisted;
        }, action, null);
    }

    private void applyServerOrLocal(
        BiFunction<net.minecraft.server.MinecraftServer, @org.jspecify.annotations.Nullable ServerPlayer, Boolean> serverAction,
        BooleanSupplier localAction,
        @org.jspecify.annotations.Nullable Runnable afterOnClient
    ) {
        IntegratedServer server = this.minecraft != null ? this.minecraft.getSingleplayerServer() : null;
        if (server != null) {
            java.util.UUID hostUuid = this.minecraft.player != null ? this.minecraft.player.getUUID() : null;
            server.execute(() -> {
                ServerPlayer host = hostUuid != null ? server.getPlayerList().getPlayer(hostUuid) : null;
                boolean persisted = serverAction.apply(server, host);
                if (this.minecraft != null) {
                    this.minecraft.execute(() -> {
                        if (!persisted) {
                            showSaveFailure();
                        }
                        if (afterOnClient != null) {
                            afterOnClient.run();
                        }
                    });
                }
            });
        } else {
            boolean persisted = localAction.getAsBoolean();
            if (!persisted) {
                showSaveFailure();
            }
            if (afterOnClient != null) {
                afterOnClient.run();
            }
        }
    }

    private void showSaveFailure() {
        String reason = HiveMindConfig.getLastSaveErrorMessage();
        if (reason == null || reason.isBlank()) {
            reason = "I/O error";
        }
        if (this.minecraft != null) {
            this.minecraft.gui.hud.getChat().addClientSystemMessage(
                Component.translatable("hivemind.command.settings_save_failed", reason).withStyle(ChatFormatting.RED)
            );
        }
    }

    private final class AffinitySlider extends AbstractSliderButton {
        private int displayPercent;

        private AffinitySlider(int width, int height, int initialPercent) {
            super(
                0,
                0,
                width,
                height,
                Component.empty(),
                Mth.clamp(initialPercent / 100.0D, 0.0D, 1.0D)
            );
            this.displayPercent = Mth.clamp(initialPercent, HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY);
            this.updateMessage();
        }

        private int snappedPercent() {
            return Mth.clamp((int) Math.round(this.value * 100.0D), HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY);
        }

        private void updateAffinityDamageIndicator(int percent) {
            if (HiveMindSettingsScreen.this.affinityDamageIndicator != null) {
                HiveMindSettingsScreen.this.affinityDamageIndicator.setMessage(buildAffinityHeartIndicatorText(percent));
            }
        }

        @Override
        protected void updateMessage() {
            boolean full = this.displayPercent >= HiveMindConfig.MAX_AFFINITY;
            Component deathBadge = Component.translatable(
                full ? "hivemind.settings.affinity.linked_tag" : "hivemind.settings.affinity.unlinked_tag"
            ).withStyle(full ? ChatFormatting.RED : ChatFormatting.GREEN);
            this.setMessage(Component.translatable("hivemind.settings.affinity.ui", this.displayPercent, deathBadge));
            updateAffinityDamageIndicator(this.displayPercent);
        }

        @Override
        protected void applyValue() {
            int percent = snappedPercent();
            this.displayPercent = percent;
            updateAffinityDamageIndicator(percent);
            applySetting(() -> HiveMindConfig.setAffinityPercent(percent));
        }
    }

    private static Component buildAffinityHeartIndicatorText(int percent) {
        if (percent <= 0) {
            return Component.translatable("hivemind.settings.affinity.heart_indicator.none")
                .withStyle(ChatFormatting.GRAY);
        }
        double requiredDamage = 200.0D / percent;
        double requiredHearts = 100.0D / percent;
        String damageText = NUMBER_FORMAT.format(requiredDamage);
        String heartsText = NUMBER_FORMAT.format(requiredHearts);
        String key = Math.abs(requiredHearts - 1.0D) < 1.0E-6D
            ? "hivemind.settings.affinity.heart_indicator.singular"
            : "hivemind.settings.affinity.heart_indicator";
        return Component.translatable(key, damageText, heartsText)
            .withStyle(ChatFormatting.GRAY);
    }

    private final class WeightSlider extends AbstractSliderButton {
        private final String labelKey;
        private final Function<Float, Boolean> setter;
        private float displayWeight;

        private WeightSlider(
            int width,
            int height,
            String labelKey,
            float initialWeight,
            Function<Float, Boolean> setter
        ) {
            super(
                0,
                0,
                width,
                height,
                Component.empty(),
                Mth.clamp(initialWeight / SLIDER_MAX_WEIGHT, 0.0D, 1.0D)
            );
            this.labelKey = labelKey;
            this.setter = setter;
            this.displayWeight = initialWeight;
            this.updateMessage();
        }

        private float snappedWeight() {
            return Math.round((float) (this.value * SLIDER_MAX_WEIGHT) * 10.0F) / 10.0F;
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.translatable(this.labelKey, String.format("%.1f", this.displayWeight)));
        }

        @Override
        protected void applyValue() {
            float weight = snappedWeight();
            this.displayWeight = weight;
            applySetting(() -> this.setter.apply(weight));
        }
    }

    private void updateMobSoundControlsState(boolean sharedMobSoundsEnabled, HiveMindConfig.MobSoundFilter filter) {
        if (this.mobSoundFilterButton != null) {
            this.mobSoundFilterButton.active = sharedMobSoundsEnabled;
        }
        if (this.mobSoundVolumeSlider != null) {
            this.mobSoundVolumeSlider.active = sharedMobSoundsEnabled && filter != HiveMindConfig.MobSoundFilter.NONE;
        }
    }

    private final class MobSoundVolumeSlider extends AbstractSliderButton {
        private int displayPercent;

        private MobSoundVolumeSlider(int width, int height, int initialPercent) {
            super(
                0,
                0,
                width,
                height,
                Component.empty(),
                Mth.clamp(initialPercent / 100.0D, 0.0D, 1.0D)
            );
            this.displayPercent = Mth.clamp(
                initialPercent,
                HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME,
                HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME
            );
            this.updateMessage();
        }

        private int snappedPercent() {
            return Mth.clamp(
                (int) Math.round(this.value * 100.0D),
                HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME,
                HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME
            );
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.translatable("hivemind.settings.shared_mob_sound_volume", this.displayPercent));
        }

        @Override
        protected void applyValue() {
            int percent = snappedPercent();
            this.displayPercent = percent;
            applySetting(() -> HiveMindConfig.setSharedMobSoundVolumePercent(percent));
        }
    }
}
