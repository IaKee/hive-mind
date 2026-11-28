package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * In-game and title-screen settings UI for Hive Mind.
 * Displays Hive Management & Ko-fi support to every player, while restricting
 * sharing controls to the active Hive's Leader or Server Host/OP.
 */
@Environment(EnvType.CLIENT)
public class HiveMindSettingsScreen extends OptionsSubScreen {
    private static final Component TITLE = Component.translatable("hivemind.settings.title");
    private static final float SLIDER_MAX_WEIGHT = 5.0F;
    private static final DecimalFormat NUMBER_FORMAT = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.US));

    private HiveSettings workingSettings = HiveSettings.defaults();
    private boolean canEditSharingRules = true;
    private boolean awaitingServerSync = false;
    private boolean lastKnownCanEdit = true;
    private String lastKnownHiveId = "";

    private MultiLineTextWidget affinityDamageIndicator;
    private CycleButton<Boolean> mainHandButton;
    private CycleButton<Boolean> wipeCreativeButton;
    private CycleButton<HiveMindConfig.MobSoundFilter> mobSoundFilterButton;
    private MobSoundVolumeSlider mobSoundVolumeSlider;

    public HiveMindSettingsScreen(Screen lastScreen, Options options) {
        super(lastScreen, options, TITLE);
    }

    @Override
    protected void init() {
        refreshPermissionsAndWorkingSettings();
        ClientHiveState.setChangeListener(this::onHiveStateUpdated);
        super.init();
    }

    @Override
    public void removed() {
        ClientHiveState.setChangeListener(null);
        super.removed();
    }

    private void onHiveStateUpdated() {
        boolean nextCanEdit = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
        String nextHiveId = ClientHiveState.getCurrentHiveId();
        if (nextCanEdit != this.lastKnownCanEdit || !nextHiveId.equals(this.lastKnownHiveId)) {
            if (this.minecraft != null) {
                this.minecraft.execute(() -> {
                    if (this.minecraft != null && this.minecraft.gui.screen() == this) {
                        this.rebuildWidgets();
                    }
                });
            }
        }
    }

    private void refreshPermissionsAndWorkingSettings() {
        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);
        this.awaitingServerSync = false;
        if (inWorld && ClientHiveState.isSynced()) {
            this.workingSettings = ClientHiveState.getCurrentHiveSettings();
            this.canEditSharingRules = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
            this.lastKnownHiveId = ClientHiveState.getCurrentHiveId();
        } else if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            // Remote server without Hive Mind, or its state has not arrived yet: edits to the local
            // config would never reach it, so stay read-only until a sync arrives (BL-021.08).
            this.workingSettings = HiveMindConfig.toHiveSettings();
            this.canEditSharingRules = false;
            this.awaitingServerSync = true;
            this.lastKnownHiveId = "";
        } else {
            this.workingSettings = HiveMindConfig.toHiveSettings();
            this.canEditSharingRules = true;
            this.lastKnownHiveId = "";
        }
        this.lastKnownCanEdit = this.canEditSharingRules;
    }

    @Override
    protected void addOptions() {
        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);

        // Section 0: Hives & Support (Visible to everyone)
        this.list.addHeader(Component.translatable("hivemind.settings.section.community"));

        if (inWorld && ClientHiveState.isSynced()) {
            Component hiveContext = Component.translatable(
                "hivemind.settings.current_hive_banner",
                ClientHiveState.getCurrentHiveDisplayName()
            ).withStyle(ChatFormatting.AQUA);
            this.list.addBig(new MultiLineTextWidget(hiveContext, this.font).setMaxWidth(310).setCentered(true));
        }

        Button manageHivesButton = Button.builder(
                Component.translatable("hivemind.settings.manage_hives"),
                btn -> ClientHiveActions.openPrimaryHiveScreen(this.minecraft, this)
            )
            .width(310)
            .tooltip(Tooltip.create(Component.translatable(
                !inWorld
                    ? "hivemind.settings.manage_hives.join_first"
                    : this.awaitingServerSync
                        ? "hivemind.settings.server_unsynced_notice"
                        : "hivemind.settings.manage_hives.tooltip"
            )))
            .build();
        manageHivesButton.active = inWorld && !this.awaitingServerSync;
        this.list.addBig(manageHivesButton);

        Button kofiButton = Button.builder(
                Component.translatable("hivemind.settings.kofi"),
                ConfirmLinkScreen.confirmLink(this, ClientHiveActions.KOFI_URI)
            )
            .width(310)
            .tooltip(Tooltip.create(Component.translatable("hivemind.settings.kofi.tooltip")))
            .build();
        this.list.addBig(kofiButton);

        if (!this.canEditSharingRules) {
            MultiLineTextWidget readOnlyNotice = new MultiLineTextWidget(
                Component.translatable(
                    this.awaitingServerSync ? "hivemind.settings.server_unsynced_notice" : "hivemind.settings.non_leader_notice"
                ).withStyle(ChatFormatting.YELLOW),
                this.font
            ).setMaxWidth(310).setCentered(true);
            this.list.addBig(readOnlyNotice);
            return;
        }

        HiveSettings s = this.workingSettings;

        // Section 1: General & Onboarding
        this.list.addHeader(Component.translatable("hivemind.settings.section.general"));

        boolean canEditGlobalToasts = !inWorld
            || this.minecraft.getSingleplayerServer() != null
            || ClientHiveState.isServerAdmin();
        if (canEditGlobalToasts) {
            this.list.addBig(
                CycleButton.onOffBuilder(HiveMindConfig.isVisitorTutorialToastsEnabled())
                    .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.visitor_toasts.tooltip")))
                    .create(
                        0,
                        0,
                        310,
                        20,
                        Component.translatable("hivemind.settings.visitor_toasts"),
                        (button, value) -> {
                            boolean persisted = HiveMindConfig.setVisitorTutorialToasts(value);
                            if (!persisted) {
                                showSaveFailure();
                            }
                        }
                    )
            );
        }

        // Section 2: Synced Inventory & Equipment
        this.list.addHeader(Component.translatable("hivemind.settings.section.slots"));

        MultiLineTextWidget dupWarning = new MultiLineTextWidget(
            Component.translatable("hivemind.settings.slots_duplication_warning").withStyle(ChatFormatting.GRAY),
            this.font
        ).setMaxWidth(310).setCentered(true);
        dupWarning.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.slots_duplication_warning.tooltip")));
        this.list.addBig(dupWarning);

        boolean hotbarSynced = s.syncHotbar();
        CycleButton<Boolean> hotbarButton = CycleButton.onOffBuilder(hotbarSynced)
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.sync_hotbar.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.sync_hotbar"),
                (button, value) -> {
                    mutateSettings(cfg -> cfg.withBooleanSetting(HiveMindConfig.KEY_SYNC_HOTBAR, value));
                    updateMainHandButtonState(value);
                }
            );
        this.list.addBig(hotbarButton);

        this.mainHandButton = CycleButton.onOffBuilder(hotbarSynced || s.syncMainHand())
            .create(
                0,
                0,
                150,
                20,
                Component.translatable("hivemind.settings.sync_main_hand"),
                (button, value) -> mutateSettings(cfg -> cfg.withBooleanSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, value))
            );
        updateMainHandButtonState(hotbarSynced);

        CycleButton<Boolean> offHandButton = smallToggle(
            "hivemind.settings.sync_off_hand",
            "hivemind.settings.sync_off_hand.tooltip",
            s.syncOffHand(),
            HiveMindConfig.KEY_SYNC_OFF_HAND
        );
        this.list.addSmall(this.mainHandButton, offHandButton);

        this.list.addSmall(
            smallToggle("hivemind.settings.sync_helmet", "hivemind.settings.sync_helmet.tooltip", s.syncHelmet(), HiveMindConfig.KEY_SYNC_HELMET),
            smallToggle("hivemind.settings.sync_chestplate", "hivemind.settings.sync_chestplate.tooltip", s.syncChestplate(), HiveMindConfig.KEY_SYNC_CHESTPLATE)
        );
        this.list.addSmall(
            smallToggle("hivemind.settings.sync_leggings", "hivemind.settings.sync_leggings.tooltip", s.syncLeggings(), HiveMindConfig.KEY_SYNC_LEGGINGS),
            smallToggle("hivemind.settings.sync_boots", "hivemind.settings.sync_boots.tooltip", s.syncBoots(), HiveMindConfig.KEY_SYNC_BOOTS)
        );

        // Section 3: Progression & Sync
        this.list.addHeader(Component.translatable("hivemind.settings.section.progression"));

        WeightSlider hungerSlider = new WeightSlider(
            150,
            20,
            "hivemind.settings.hunger_weight",
            s.hungerWeight(),
            HiveSettings::withHungerWeight
        );
        hungerSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.hunger_weight.tooltip")));

        WeightSlider xpSlider = new WeightSlider(
            150,
            20,
            "hivemind.settings.xp_weight",
            s.xpWeight(),
            HiveSettings::withXpWeight
        );
        xpSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.xp_weight.tooltip")));
        this.list.addSmall(hungerSlider, xpSlider);

        this.list.addBig(
            bigToggle(
                "hivemind.settings.sync_advancements",
                "hivemind.settings.sync_advancements.tooltip",
                s.syncAdvancements(),
                HiveMindConfig.KEY_SYNC_ADVANCEMENTS
            )
        );

        this.list.addBig(
            bigToggle(
                "hivemind.settings.sync_effects",
                "hivemind.settings.sync_effects.tooltip",
                s.syncEffects(),
                HiveMindConfig.KEY_SYNC_EFFECTS
            )
        );

        // Section 4: Combat & Scaling
        this.list.addHeader(Component.translatable("hivemind.settings.section.combat"));

        this.list.addBig(
            bigToggle("hivemind.settings.shared_knockback", "hivemind.settings.shared_knockback.tooltip", s.sharedKnockback(), HiveMindConfig.KEY_SHARED_KNOCKBACK)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.friendly_pets", "hivemind.settings.friendly_pets.tooltip", s.friendlyPets(), HiveMindConfig.KEY_FRIENDLY_PETS)
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.lava_damage_mode",
                "hivemind.settings.lava_damage_mode.tooltip",
                s.lavaDamageMode(),
                HiveSettings::withLavaDamageMode
            )
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.dot_damage_mode",
                "hivemind.settings.dot_damage_mode.tooltip",
                s.dotDamageMode(),
                HiveSettings::withDotDamageMode
            )
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.underwater_breath_mode",
                "hivemind.settings.underwater_breath_mode.tooltip",
                s.underwaterBreathMode(),
                HiveSettings::withUnderwaterBreathMode
            )
        );

        // Section 5: Death Rules
        this.list.addHeader(Component.translatable("hivemind.settings.section.death"));

        boolean excludeCreative = s.excludeCreativeFromDeath();
        CycleButton<Boolean> excludeCreativeButton = CycleButton.onOffBuilder(excludeCreative)
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.exclude_creative.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.exclude_creative"),
                (button, value) -> {
                    mutateSettings(cfg -> cfg.withBooleanSetting(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, value));
                    if (this.wipeCreativeButton != null) {
                        this.wipeCreativeButton.active = value;
                    }
                }
            );
        this.list.addBig(excludeCreativeButton);

        this.wipeCreativeButton = bigToggle(
            "hivemind.settings.wipe_creative",
            "hivemind.settings.wipe_creative.tooltip",
            s.wipeCreativeInventoryOnDeath(),
            HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH
        );
        this.wipeCreativeButton.active = excludeCreative;
        this.list.addBig(this.wipeCreativeButton);

        this.list.addBig(
            bigToggle("hivemind.settings.random_death_loot", "hivemind.settings.random_death_loot.tooltip", s.randomDeathLoot(), HiveMindConfig.KEY_RANDOM_DEATH_LOOT)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.comunism", "hivemind.settings.comunism.tooltip", s.comunism(), HiveMindConfig.KEY_COMUNISM)
        );

        // Section 6: Teleport & Audio
        this.list.addHeader(Component.translatable("hivemind.settings.section.world_audio"));

        this.list.addBig(
            bigToggle("hivemind.settings.shared_ender_pearl", "hivemind.settings.shared_ender_pearl.tooltip", s.sharedEnderPearl(), HiveMindConfig.KEY_SHARED_ENDER_PEARL)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.shared_portals", "hivemind.settings.shared_portals.tooltip", s.sharedPortals(), HiveMindConfig.KEY_SHARED_PORTALS)
        );

        boolean sharedMobSounds = s.sharedMobSounds();
        HiveMindConfig.MobSoundFilter initialMobSoundFilter = s.sharedMobSoundFilter();
        CycleButton<Boolean> sharedMobSoundsButton = CycleButton.onOffBuilder(sharedMobSounds)
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sounds.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.shared_mob_sounds"),
                (button, value) -> {
                    mutateSettings(cfg -> cfg.withBooleanSetting(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, value));
                    HiveMindConfig.MobSoundFilter currentFilter = this.mobSoundFilterButton != null
                        ? this.mobSoundFilterButton.getValue()
                        : this.workingSettings.sharedMobSoundFilter();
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
                    mutateSettings(cfg -> cfg.withSharedMobSoundFilter(value));
                    updateMobSoundControlsState(sharedMobSoundsButton.getValue(), value);
                }
            );
        this.list.addBig(this.mobSoundFilterButton);

        this.mobSoundVolumeSlider = new MobSoundVolumeSlider(310, 20, s.sharedMobSoundVolume());
        this.mobSoundVolumeSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sound_volume.tooltip")));
        this.list.addBig(this.mobSoundVolumeSlider);

        updateMobSoundControlsState(sharedMobSounds, initialMobSoundFilter);

        this.list.addBig(
            bigToggle("hivemind.settings.underwater_muffle", "hivemind.settings.underwater_muffle.tooltip", s.underwaterMuffle(), HiveMindConfig.KEY_UNDERWATER_MUFFLE)
        );
        this.list.addBig(
            bigToggle("hivemind.settings.shared_cave_sounds", "hivemind.settings.shared_cave_sounds.tooltip", s.sharedCaveSounds(), HiveMindConfig.KEY_SHARED_CAVE_SOUNDS)
        );

        // Section 7: Affinity (Experimental)
        this.list.addHeader(Component.translatable("hivemind.settings.section.affinity_experimental"));

        MultiLineTextWidget experimentalNotice = new MultiLineTextWidget(
            Component.translatable("hivemind.settings.affinity.experimental_notice").withStyle(ChatFormatting.YELLOW),
            this.font
        ).setMaxWidth(310).setCentered(true);
        experimentalNotice.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.experimental_notice.tooltip")));
        this.list.addBig(experimentalNotice);

        AffinitySlider affinitySlider = new AffinitySlider(310, 20, s.affinity());
        affinitySlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.tooltip")));
        this.list.addBig(affinitySlider);

        this.affinityDamageIndicator = new MultiLineTextWidget(
            buildAffinityHeartIndicatorText(s.affinity()),
            this.font
        ).setMaxWidth(310).setCentered(true);
        this.affinityDamageIndicator.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.heart_indicator.tooltip")));
        this.list.addBig(this.affinityDamageIndicator);
    }

    @Override
    protected void addFooter() {
        LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
        if (this.canEditSharingRules) {
            footer.addChild(
                Button.builder(Component.translatable("hivemind.settings.reset"), button -> {
                    if (!ClientHiveState.isInWorld(this.minecraft)
                        || this.minecraft.getSingleplayerServer() != null
                        || ClientHiveState.isServerAdmin()) {
                        HiveMindConfig.setVisitorTutorialToasts(true);
                    }
                    mutateSettings(ignored -> HiveSettings.defaults());
                    if (this.minecraft != null && this.minecraft.gui.screen() == this) {
                        this.rebuildWidgets();
                    }
                }).width(150).build()
            );
            footer.addChild(
                Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
                    .width(150)
                    .build()
            );
        } else {
            footer.addChild(
                Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
                    .width(200)
                    .build()
            );
        }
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
            this.mainHandButton.setValue(this.workingSettings.syncMainHand());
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
                (button, value) -> mutateSettings(cfg -> cfg.withBooleanSetting(configKey, value))
            );
    }

    private CycleButton<HiveMindConfig.MultiMemberScalingMode> bigScalingModeCycle(
        String labelKey,
        String tooltipKey,
        HiveMindConfig.MultiMemberScalingMode initialValue,
        ScalingMutator mutator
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
                (button, value) -> mutateSettings(cfg -> mutator.apply(cfg, value))
            );
    }

    private void mutateSettings(UnaryOperator<HiveSettings> operator) {
        HiveSettings next = operator.apply(this.workingSettings).sanitized();
        this.workingSettings = next;

        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.updateHiveSettings(ClientHiveState.getCurrentHiveId(), next);
            return;
        }
        if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            return;
        }

        boolean persisted = HiveMindConfig.applyHiveSettings(next);
        if (!persisted) {
            showSaveFailure();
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

    @FunctionalInterface
    private interface BoolMutator {
        HiveSettings apply(HiveSettings current, boolean value);
    }

    @FunctionalInterface
    private interface WeightMutator {
        HiveSettings apply(HiveSettings current, float weight);
    }

    @FunctionalInterface
    private interface ScalingMutator {
        HiveSettings apply(HiveSettings current, HiveMindConfig.MultiMemberScalingMode mode);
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
            mutateSettings(cfg -> cfg.withAffinity(percent));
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
        private final WeightMutator mutator;
        private float displayWeight;

        private WeightSlider(
            int width,
            int height,
            String labelKey,
            float initialWeight,
            WeightMutator mutator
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
            this.mutator = mutator;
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
            mutateSettings(cfg -> this.mutator.apply(cfg, weight));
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
            mutateSettings(cfg -> cfg.withSharedMobSoundVolume(percent));
        }
    }
}
