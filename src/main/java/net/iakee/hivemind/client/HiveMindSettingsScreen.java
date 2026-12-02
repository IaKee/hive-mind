package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.iakee.hivemind.network.HiveMindUpdateWorldHiveConfigPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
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
    private boolean lastKnownCanEditWorldHive = true;
    private @Nullable Boolean knownAdminState;
    private String lastKnownHiveId = "";
    private String workingDefaultHiveName = HiveMindConfig.DEFAULT_WORLD_HIVE_NAME;
    private DefaultHiveJoinMode workingDefaultHiveJoinMode = DefaultHiveJoinMode.EVERYONE;
    private String workingDefaultHiveMembers = "";
    private boolean workingAllowNoHive = false;
    private boolean worldHiveTextDirty = false;
    private boolean defaultHiveNameDirty = false;
    private boolean defaultHiveMembersDirty = false;
    private String baselineDefaultHiveName = HiveMindConfig.DEFAULT_WORLD_HIVE_NAME;
    private DefaultHiveJoinMode baselineDefaultHiveJoinMode = DefaultHiveJoinMode.EVERYONE;
    private String baselineDefaultHiveMembers = "";
    private boolean baselineAllowNoHive = false;

    private final Map<String, CycleButton<Boolean>> booleanButtons = new LinkedHashMap<>();
    private final Map<String, CycleButton<HiveMindConfig.MultiMemberScalingMode>> scalingModeButtons = new LinkedHashMap<>();
    private @Nullable CycleButton<Boolean> visitorToastsButton;
    private @Nullable CycleButton<HiveInvitePermission> invitePermissionButton;
    private @Nullable EditBox defaultHiveNameBox;
    private @Nullable CycleButton<DefaultHiveJoinMode> defaultHiveJoinModeButton;
    private @Nullable EditBox defaultHiveMembersBox;
    private @Nullable CycleButton<Boolean> allowNoHiveButton;
    private @Nullable Button applyWorldHiveButton;
    private @Nullable Button configureSlotsButton;
    private @Nullable MultiLineTextWidget affinityDamageIndicator;
    private @Nullable CycleButton<Boolean> mainHandButton;
    private @Nullable CycleButton<Boolean> wipeCreativeButton;
    private @Nullable CycleButton<HiveMindConfig.MobSoundFilter> mobSoundFilterButton;
    private @Nullable WeightSlider hungerSlider;
    private @Nullable WeightSlider xpSlider;
    private @Nullable MobSoundVolumeSlider mobSoundVolumeSlider;
    private @Nullable AffinitySlider affinitySlider;

    public HiveMindSettingsScreen(Screen lastScreen, Options options) {
        super(lastScreen, options, TITLE);
        this.knownAdminState = ClientHiveState.isSynced() ? ClientHiveState.isServerAdmin() : null;
    }

    public @Nullable Screen getLastScreen() {
        return this.lastScreen;
    }

    @Override
    protected void init() {
        refreshPermissionsAndWorkingSettings();
        ClientHiveState.setChangeListener(this::onHiveStateUpdated);
        super.init();
    }

    @Override
    public void added() {
        super.added();
        ClientHiveState.setChangeListener(this::onHiveStateUpdated);
        refreshPermissionsAndWorkingSettings();
        boolean visitorToasts = (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced())
            ? ClientHiveState.isVisitorTutorialToastsEnabled()
            : HiveMindConfig.isVisitorTutorialToastsEnabled();
        syncWidgetsFromServerState(this.workingSettings, visitorToasts);
    }

    @Override
    public void removed() {
        for (DeferredCommitSlider slider : allSliders()) {
            if (slider != null) {
                slider.flushPendingOnClose();
            }
        }
        if (this.worldHiveTextDirty && canEditGlobalToasts()) {
            commitWorldHiveConfig();
        }
        ClientHiveState.setChangeListener(null);
        super.removed();
    }

    private void onHiveStateUpdated() {
        boolean nextCanEdit = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
        boolean nextCanEditWorldHive = canEditGlobalToasts();
        String nextHiveId = ClientHiveState.getCurrentHiveId();
        if (this.minecraft == null) {
            return;
        }
        this.minecraft.execute(() -> {
            if (this.minecraft.gui.screen() != this) {
                return;
            }
            if (ClientHiveState.isSynced()) {
                boolean nowAdmin = ClientHiveState.isServerAdmin();
                if (Boolean.FALSE.equals(this.knownAdminState) && nowAdmin) {
                    this.knownAdminState = Boolean.TRUE;
                    this.minecraft.gui.setScreen(null);
                    return;
                }
                this.knownAdminState = nowAdmin;
            }
            if (nextCanEdit != this.lastKnownCanEdit
                || nextCanEditWorldHive != this.lastKnownCanEditWorldHive
                || !nextHiveId.equals(this.lastKnownHiveId)) {
                this.rebuildWidgets();
                return;
            }
            if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
                syncWidgetsFromServerState(
                    ClientHiveState.getCurrentHiveSettings(),
                    ClientHiveState.isVisitorTutorialToastsEnabled()
                );
            }
        });
    }

    private void syncWidgetsFromServerState(HiveSettings syncedSettings, boolean syncedVisitorToasts) {
        HiveSettings clean = syncedSettings.sanitized();
        this.workingSettings = clean;
        mergeWorldHiveBaselineFromServer();

        if (this.visitorToastsButton != null) {
            this.visitorToastsButton.setValue(syncedVisitorToasts);
        }
        if (this.invitePermissionButton != null) {
            this.invitePermissionButton.setValue(clean.invitePermission());
        }
        if (this.defaultHiveJoinModeButton != null) {
            this.defaultHiveJoinModeButton.setValue(this.workingDefaultHiveJoinMode);
        }
        if (this.allowNoHiveButton != null) {
            this.allowNoHiveButton.setValue(this.workingAllowNoHive);
        }
        if (this.defaultHiveNameBox != null && !this.defaultHiveNameDirty) {
            this.defaultHiveNameBox.setValue(this.workingDefaultHiveName);
            this.defaultHiveNameDirty = false;
        }
        if (this.defaultHiveMembersBox != null && !this.defaultHiveMembersDirty) {
            this.defaultHiveMembersBox.setValue(this.workingDefaultHiveMembers);
            this.defaultHiveMembersDirty = false;
        }
        this.worldHiveTextDirty = this.defaultHiveNameDirty || this.defaultHiveMembersDirty;

        syncBooleanButton(HiveMindConfig.KEY_SYNC_HOTBAR, clean.syncHotbar());
        updateMainHandButtonState(clean.syncHotbar());
        syncBooleanButton(HiveMindConfig.KEY_SYNC_OFF_HAND, clean.syncOffHand());
        syncBooleanButton(HiveMindConfig.KEY_SYNC_HELMET, clean.syncHelmet());
        syncBooleanButton(HiveMindConfig.KEY_SYNC_CHESTPLATE, clean.syncChestplate());
        syncBooleanButton(HiveMindConfig.KEY_SYNC_LEGGINGS, clean.syncLeggings());
        syncBooleanButton(HiveMindConfig.KEY_SYNC_BOOTS, clean.syncBoots());
        syncBooleanButton(HiveMindConfig.KEY_SHARED_STORAGE, clean.sharedStorage());
        updateConfigureSlotsButtonLabel(clean);
        syncBooleanButton(HiveMindConfig.KEY_SYNC_ADVANCEMENTS, clean.syncAdvancements());
        syncBooleanButton(HiveMindConfig.KEY_SYNC_EFFECTS, clean.syncEffects());
        syncBooleanButton(HiveMindConfig.KEY_SHARED_KNOCKBACK, clean.sharedKnockback());
        syncBooleanButton(HiveMindConfig.KEY_FRIENDLY_PETS, clean.friendlyPets());
        syncBooleanButton(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, clean.excludeCreativeFromDeath());
        syncBooleanButton(HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH, clean.wipeCreativeInventoryOnDeath());
        if (this.wipeCreativeButton != null) {
            this.wipeCreativeButton.active = clean.excludeCreativeFromDeath();
        }
        syncBooleanButton(HiveMindConfig.KEY_RANDOM_DEATH_LOOT, clean.randomDeathLoot());
        syncBooleanButton(HiveMindConfig.KEY_COMUNISM, clean.comunism());
        syncBooleanButton(HiveMindConfig.KEY_SHARED_ENDER_PEARL, clean.sharedEnderPearl());
        syncBooleanButton(HiveMindConfig.KEY_SHARED_PORTALS, clean.sharedPortals());
        syncBooleanButton(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, clean.sharedMobSounds());
        syncBooleanButton(HiveMindConfig.KEY_UNDERWATER_MUFFLE, clean.underwaterMuffle());
        syncBooleanButton(HiveMindConfig.KEY_SHARED_CAVE_SOUNDS, clean.sharedCaveSounds());

        syncScalingModeButton(HiveMindConfig.KEY_LAVA_DAMAGE_MODE, clean.lavaDamageMode());
        syncScalingModeButton(HiveMindConfig.KEY_DOT_DAMAGE_MODE, clean.dotDamageMode());
        syncScalingModeButton(HiveMindConfig.KEY_UNDERWATER_BREATH_MODE, clean.underwaterBreathMode());

        if (this.mobSoundFilterButton != null) {
            this.mobSoundFilterButton.setValue(clean.sharedMobSoundFilter());
        }
        updateMobSoundControlsState(clean.sharedMobSounds(), clean.sharedMobSoundFilter());

        if (this.hungerSlider != null && !this.hungerSlider.isEditing()) {
            this.hungerSlider.syncWeight(clean.hungerWeight());
        }
        if (this.xpSlider != null && !this.xpSlider.isEditing()) {
            this.xpSlider.syncWeight(clean.xpWeight());
        }
        if (this.mobSoundVolumeSlider != null && !this.mobSoundVolumeSlider.isEditing()) {
            this.mobSoundVolumeSlider.syncPercent(clean.sharedMobSoundVolume());
        }
        if (this.affinitySlider != null && !this.affinitySlider.isEditing()) {
            this.affinitySlider.syncPercent(clean.affinity());
        }
    }

    private void syncBooleanButton(String key, boolean value) {
        CycleButton<Boolean> button = this.booleanButtons.get(key);
        if (button != null) {
            button.setValue(value);
        }
    }

    private void syncScalingModeButton(String key, HiveMindConfig.MultiMemberScalingMode mode) {
        CycleButton<HiveMindConfig.MultiMemberScalingMode> button = this.scalingModeButtons.get(key);
        if (button != null) {
            button.setValue(mode);
        }
    }

    private List<DeferredCommitSlider> allSliders() {
        return java.util.Arrays.asList(this.hungerSlider, this.xpSlider, this.mobSoundVolumeSlider, this.affinitySlider);
    }

    private void refreshPermissionsAndWorkingSettings() {
        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);
        this.awaitingServerSync = false;
        if (inWorld && ClientHiveState.isSynced()) {
            this.workingSettings = ClientHiveState.getCurrentHiveSettings();
            this.canEditSharingRules = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
            this.lastKnownHiveId = ClientHiveState.getCurrentHiveId();
            this.workingDefaultHiveName = ClientHiveState.getDefaultHiveName();
            this.workingDefaultHiveJoinMode = ClientHiveState.getDefaultHiveJoinMode();
            this.workingDefaultHiveMembers = ClientHiveState.getDefaultHiveMembers();
            this.workingAllowNoHive = ClientHiveState.isAllowNoHive();
        } else if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            // Remote server without Hive Mind, or its state has not arrived yet: edits to the local
            // config would never reach it, so stay read-only until a sync arrives (BL-021.08).
            this.workingSettings = HiveMindConfig.toHiveSettings();
            this.canEditSharingRules = false;
            this.awaitingServerSync = true;
            this.lastKnownHiveId = "";
            this.workingDefaultHiveName = HiveMindConfig.getDefaultHiveName();
            this.workingDefaultHiveJoinMode = HiveMindConfig.getDefaultHiveJoinMode();
            this.workingDefaultHiveMembers = HiveMindConfig.getDefaultHiveMembers();
            this.workingAllowNoHive = HiveMindConfig.isAllowNoHive();
        } else {
            this.workingSettings = HiveMindConfig.toHiveSettings();
            this.canEditSharingRules = true;
            this.lastKnownHiveId = "";
            this.workingDefaultHiveName = HiveMindConfig.getDefaultHiveName();
            this.workingDefaultHiveJoinMode = HiveMindConfig.getDefaultHiveJoinMode();
            this.workingDefaultHiveMembers = HiveMindConfig.getDefaultHiveMembers();
            this.workingAllowNoHive = HiveMindConfig.isAllowNoHive();
        }
        this.worldHiveTextDirty = false;
        this.defaultHiveNameDirty = false;
        this.defaultHiveMembersDirty = false;
        this.baselineDefaultHiveName = this.workingDefaultHiveName;
        this.baselineDefaultHiveJoinMode = this.workingDefaultHiveJoinMode;
        this.baselineDefaultHiveMembers = this.workingDefaultHiveMembers;
        this.baselineAllowNoHive = this.workingAllowNoHive;
        this.lastKnownCanEdit = this.canEditSharingRules;
        this.lastKnownCanEditWorldHive = canEditGlobalToasts();
    }

    @Override
    protected void addOptions() {
        this.booleanButtons.clear();
        this.scalingModeButtons.clear();
        this.visitorToastsButton = null;
        this.invitePermissionButton = null;
        this.defaultHiveNameBox = null;
        this.defaultHiveJoinModeButton = null;
        this.defaultHiveMembersBox = null;
        this.allowNoHiveButton = null;
        this.applyWorldHiveButton = null;
        this.configureSlotsButton = null;
        this.mainHandButton = null;
        this.wipeCreativeButton = null;
        this.mobSoundFilterButton = null;
        this.hungerSlider = null;
        this.xpSlider = null;
        this.mobSoundVolumeSlider = null;
        this.affinitySlider = null;
        this.affinityDamageIndicator = null;

        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);
        boolean syncedInWorld = inWorld && ClientHiveState.isSynced();

        // Section 0: Hives & Support (Visible to everyone)
        this.list.addHeader(Component.translatable("hivemind.settings.section.community"));

        if (syncedInWorld) {
            Component hiveContext = ClientHiveState.isInHive()
                ? Component.translatable("hivemind.settings.current_hive_banner", ClientHiveState.getCurrentHiveDisplayName())
                : Component.translatable("hivemind.settings.current_hive_banner.solo");
            this.list.addBig(new MultiLineTextWidget(hiveContext.copy().withStyle(ChatFormatting.AQUA), this.font).setMaxWidth(310).setCentered(true));
        } else if (!inWorld) {
            MultiLineTextWidget localScopeNotice = new MultiLineTextWidget(
                Component.translatable("hivemind.settings.local_scope_notice").withStyle(ChatFormatting.GOLD),
                this.font
            ).setMaxWidth(310).setCentered(true);
            localScopeNotice.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.local_scope_notice.tooltip")));
            this.list.addBig(localScopeNotice);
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

        if (canEditGlobalToasts()) {
            boolean initialVisitorToasts = syncedInWorld
                ? ClientHiveState.isVisitorTutorialToastsEnabled()
                : HiveMindConfig.isVisitorTutorialToastsEnabled();
            this.visitorToastsButton = CycleButton.onOffBuilder(initialVisitorToasts)
                .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.visitor_toasts.tooltip")))
                .create(
                    0,
                    0,
                    310,
                    20,
                    Component.translatable("hivemind.settings.visitor_toasts"),
                    (button, value) -> applyVisitorTutorialToasts(value)
                );
            this.list.addBig(this.visitorToastsButton);
        }

        this.invitePermissionButton = CycleButton.<HiveInvitePermission>builder(
                value -> Component.translatable(value.translationKey()),
                s.invitePermission()
            )
            .withValues(HiveInvitePermission.values())
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.invite_permission.tooltip")))
            .create(
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.invite_permission"),
                (btn, value) -> mutateInvitePermission(value)
            );
        this.list.addBig(this.invitePermissionButton);

        if (canEditGlobalToasts()) {
            // Default World Hive Settings (Host/OP / offline config)
            this.list.addHeader(Component.translatable("hivemind.settings.section.world_hive"));

            this.defaultHiveNameBox = new EditBox(
                this.font,
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.default_hive_name")
            );
            this.defaultHiveNameBox.setMaxLength(HiveMindConfig.MAX_DEFAULT_HIVE_NAME_LENGTH);
            this.defaultHiveNameBox.setHint(Component.translatable("hivemind.settings.default_hive_name.hint"));
            this.defaultHiveNameBox.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.default_hive_name.tooltip")));
            this.defaultHiveNameBox.setValue(this.workingDefaultHiveName);
            this.defaultHiveNameBox.setResponder(val -> {
                this.workingDefaultHiveName = val;
                this.defaultHiveNameDirty = true;
                this.worldHiveTextDirty = true;
            });
            this.list.addBig(this.defaultHiveNameBox);

            this.defaultHiveJoinModeButton = CycleButton.<DefaultHiveJoinMode>builder(
                    value -> Component.translatable(value.translationKey()),
                    this.workingDefaultHiveJoinMode
                )
                .withValues(DefaultHiveJoinMode.values())
                .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.default_hive_join_mode.tooltip")))
                .create(
                    0,
                    0,
                    310,
                    20,
                    Component.translatable("hivemind.settings.default_hive_join_mode"),
                    (btn, value) -> {
                        this.workingDefaultHiveJoinMode = value;
                        commitWorldHiveConfig();
                    }
                );
            this.list.addBig(this.defaultHiveJoinModeButton);

            this.defaultHiveMembersBox = new EditBox(
                this.font,
                0,
                0,
                310,
                20,
                Component.translatable("hivemind.settings.default_hive_members")
            );
            this.defaultHiveMembersBox.setMaxLength(512);
            this.defaultHiveMembersBox.setHint(Component.translatable("hivemind.settings.default_hive_members.hint"));
            this.defaultHiveMembersBox.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.default_hive_members.tooltip")));
            this.defaultHiveMembersBox.setValue(this.workingDefaultHiveMembers);
            this.defaultHiveMembersBox.setResponder(val -> {
                this.workingDefaultHiveMembers = val;
                this.defaultHiveMembersDirty = true;
                this.worldHiveTextDirty = true;
            });
            this.list.addBig(this.defaultHiveMembersBox);

            this.allowNoHiveButton = CycleButton.onOffBuilder(this.workingAllowNoHive)
                .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.allow_no_hive.tooltip")))
                .create(
                    0,
                    0,
                    310,
                    20,
                    Component.translatable("hivemind.settings.allow_no_hive"),
                    (btn, value) -> {
                        this.workingAllowNoHive = value;
                        commitWorldHiveConfig();
                    }
                );
            this.list.addBig(this.allowNoHiveButton);

            this.applyWorldHiveButton = Button.builder(
                    Component.translatable("hivemind.settings.world_hive.apply"),
                    btn -> commitWorldHiveConfig()
                )
                .width(310)
                .tooltip(Tooltip.create(Component.translatable("hivemind.settings.world_hive.apply.tooltip")))
                .build();
            this.list.addBig(this.applyWorldHiveButton);
        }

        // Section 2: Synced Inventory & Equipment
        this.list.addHeader(Component.translatable("hivemind.settings.section.slots"));

        this.configureSlotsButton = Button.builder(
                buildConfigureSlotsLabel(s),
                btn -> {
                    String targetId = syncedInWorld ? ClientHiveState.getCurrentHiveId() : null;
                    String targetName = syncedInWorld ? ClientHiveState.getCurrentHiveDisplayName() : null;
                    ClientHiveActions.openInventorySlotsScreen(this.minecraft, this, targetId, targetName, this.workingSettings);
                }
            )
            .width(310)
            .tooltip(Tooltip.create(Component.translatable("hivemind.settings.configure_slots.tooltip")))
            .build();
        this.list.addBig(this.configureSlotsButton);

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
                    mutateBooleanSetting(HiveMindConfig.KEY_SYNC_HOTBAR, value);
                    updateMainHandButtonState(value);
                }
            );
        this.booleanButtons.put(HiveMindConfig.KEY_SYNC_HOTBAR, hotbarButton);
        this.list.addBig(hotbarButton);

        this.mainHandButton = CycleButton.onOffBuilder(hotbarSynced && s.syncMainHand())
            .create(
                0,
                0,
                150,
                20,
                Component.translatable("hivemind.settings.sync_main_hand"),
                (button, value) -> mutateBooleanSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, value)
            );
        this.booleanButtons.put(HiveMindConfig.KEY_SYNC_MAIN_HAND, this.mainHandButton);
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
        this.list.addBig(
            bigToggle("hivemind.settings.shared_storage", "hivemind.settings.shared_storage.tooltip", s.sharedStorage(), HiveMindConfig.KEY_SHARED_STORAGE)
        );

        // Section 3: Progression & Sync
        this.list.addHeader(Component.translatable("hivemind.settings.section.progression"));

        this.hungerSlider = new WeightSlider(
            150,
            20,
            "hivemind.settings.hunger_weight",
            HiveMindConfig.KEY_HUNGER_WEIGHT,
            s.hungerWeight(),
            HiveSettings::hungerWeight
        );
        this.hungerSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.hunger_weight.tooltip")));

        this.xpSlider = new WeightSlider(
            150,
            20,
            "hivemind.settings.xp_weight",
            HiveMindConfig.KEY_XP_WEIGHT,
            s.xpWeight(),
            HiveSettings::xpWeight
        );
        this.xpSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.xp_weight.tooltip")));
        this.list.addSmall(this.hungerSlider, this.xpSlider);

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
                HiveMindConfig.KEY_LAVA_DAMAGE_MODE
            )
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.dot_damage_mode",
                "hivemind.settings.dot_damage_mode.tooltip",
                s.dotDamageMode(),
                HiveMindConfig.KEY_DOT_DAMAGE_MODE
            )
        );
        this.list.addBig(
            bigScalingModeCycle(
                "hivemind.settings.underwater_breath_mode",
                "hivemind.settings.underwater_breath_mode.tooltip",
                s.underwaterBreathMode(),
                HiveMindConfig.KEY_UNDERWATER_BREATH_MODE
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
                    mutateBooleanSetting(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, value);
                    if (this.wipeCreativeButton != null) {
                        this.wipeCreativeButton.active = value;
                    }
                }
            );
        this.booleanButtons.put(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, excludeCreativeButton);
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
                    mutateBooleanSetting(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, value);
                    HiveMindConfig.MobSoundFilter currentFilter = this.mobSoundFilterButton != null
                        ? this.mobSoundFilterButton.getValue()
                        : this.workingSettings.sharedMobSoundFilter();
                    updateMobSoundControlsState(value, currentFilter);
                }
            );
        this.booleanButtons.put(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, sharedMobSoundsButton);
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
                    mutateMobSoundFilter(value);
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

        this.affinitySlider = new AffinitySlider(310, 20, s.affinity());
        this.affinitySlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.tooltip")));
        this.list.addBig(this.affinitySlider);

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
                Button.builder(Component.translatable("hivemind.settings.reset"), button -> resetAllToDefaults())
                    .width(150)
                    .build()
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

    private boolean canEditGlobalToasts() {
        return !ClientHiveState.isInWorld(this.minecraft)
            || (this.minecraft != null && this.minecraft.getSingleplayerServer() != null)
            || ClientHiveState.isServerAdmin();
    }

    private void applyVisitorTutorialToasts(boolean enabled) {
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.updateVisitorTutorialToasts(enabled);
            return;
        }
        if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            return;
        }
        if (!HiveMindConfig.setVisitorTutorialToasts(enabled)) {
            showSaveFailure();
        }
    }

    private void resetAllToDefaults() {
        if (canEditGlobalToasts()) {
            applyVisitorTutorialToasts(true);
            if (this.visitorToastsButton != null) {
                this.visitorToastsButton.setValue(true);
            }
        }
        this.workingSettings = HiveSettings.defaults();
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.resetHiveSettings(ClientHiveState.getCurrentHiveId());
            syncWidgetsFromServerState(this.workingSettings, canEditGlobalToasts() || ClientHiveState.isVisitorTutorialToastsEnabled());
            return;
        }
        if (!ClientHiveState.isMultiplayerSession(this.minecraft)) {
            if (!HiveMindConfig.applyHiveSettings(this.workingSettings)) {
                showSaveFailure();
            }
        }
        if (this.minecraft != null && this.minecraft.gui.screen() == this) {
            this.rebuildWidgets();
        }
    }

    private void updateMainHandButtonState(boolean hotbarSynced) {
        if (this.mainHandButton == null) {
            return;
        }
        if (hotbarSynced) {
            this.mainHandButton.setValue(this.workingSettings.syncMainHand());
            this.mainHandButton.active = true;
            this.mainHandButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.sync_main_hand.tooltip")));
        } else {
            this.mainHandButton.setValue(false);
            this.mainHandButton.active = false;
            this.mainHandButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.sync_main_hand.coupled_tooltip")));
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
        CycleButton<Boolean> button = CycleButton.onOffBuilder(initialValue)
            .withTooltip(v -> Tooltip.create(Component.translatable(tooltipKey)))
            .create(
                0,
                0,
                width,
                20,
                Component.translatable(labelKey),
                (btn, value) -> mutateBooleanSetting(configKey, value)
            );
        this.booleanButtons.put(configKey, button);
        return button;
    }

    private CycleButton<HiveMindConfig.MultiMemberScalingMode> bigScalingModeCycle(
        String labelKey,
        String tooltipKey,
        HiveMindConfig.MultiMemberScalingMode initialValue,
        String configKey
    ) {
        CycleButton<HiveMindConfig.MultiMemberScalingMode> button = CycleButton.<HiveMindConfig.MultiMemberScalingMode>builder(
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
                (btn, value) -> mutateScalingMode(configKey, value)
            );
        this.scalingModeButtons.put(configKey, button);
        return button;
    }

    private void mutateBooleanSetting(String key, boolean value) {
        applyMutation(
            cfg -> cfg.withBooleanSetting(key, value),
            () -> HiveMindUpdateSettingsPayload.booleanDelta(ClientHiveState.getCurrentHiveId(), key, value)
        );
    }

    private void mutateIntSetting(String key, int value) {
        applyMutation(
            cfg -> cfg.withIntSetting(key, value),
            () -> HiveMindUpdateSettingsPayload.intDelta(ClientHiveState.getCurrentHiveId(), key, value)
        );
    }

    private void mutateFloatSetting(String key, float value) {
        applyMutation(
            cfg -> cfg.withFloatSetting(key, value),
            () -> HiveMindUpdateSettingsPayload.floatDelta(ClientHiveState.getCurrentHiveId(), key, value)
        );
    }

    private void mutateMobSoundFilter(HiveMindConfig.MobSoundFilter filter) {
        applyMutation(
            cfg -> cfg.withSharedMobSoundFilter(filter),
            () -> HiveMindUpdateSettingsPayload.mobSoundFilterDelta(ClientHiveState.getCurrentHiveId(), filter)
        );
    }

    private void mutateScalingMode(String key, HiveMindConfig.MultiMemberScalingMode mode) {
        applyMutation(
            cfg -> cfg.withScalingModeSetting(key, mode),
            () -> HiveMindUpdateSettingsPayload.scalingModeDelta(ClientHiveState.getCurrentHiveId(), key, mode)
        );
    }

    private void mutateInvitePermission(HiveInvitePermission permission) {
        applyMutation(
            cfg -> cfg.withInvitePermission(permission),
            () -> HiveMindUpdateSettingsPayload.invitePermissionDelta(ClientHiveState.getCurrentHiveId(), permission)
        );
    }

    private void commitWorldHiveConfig() {
        String name = this.defaultHiveNameBox != null ? this.defaultHiveNameBox.getValue() : this.workingDefaultHiveName;
        String members = this.defaultHiveMembersBox != null ? this.defaultHiveMembersBox.getValue() : this.workingDefaultHiveMembers;
        String cleanName = HiveMindConfig.sanitizeDefaultHiveName(name);
        String cleanMembers = HiveMindConfig.sanitizeDefaultHiveMembers(members);
        this.workingDefaultHiveName = cleanName;
        this.workingDefaultHiveMembers = cleanMembers;
        if (this.defaultHiveNameBox != null && !cleanName.equals(this.defaultHiveNameBox.getValue())) {
            this.defaultHiveNameBox.setValue(cleanName);
        }
        if (this.defaultHiveMembersBox != null && !cleanMembers.equals(this.defaultHiveMembersBox.getValue())) {
            this.defaultHiveMembersBox.setValue(cleanMembers);
        }
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            int changedFields = worldHiveChangedFields();
            ClientHiveActions.updateWorldHiveConfig(
                changedFields,
                cleanName,
                this.workingDefaultHiveJoinMode,
                cleanMembers,
                this.workingAllowNoHive,
                ClientHiveState.isShowKofiButton()
            );
            return;
        }
        if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            return;
        }
        if (!HiveMindConfig.applyWorldHiveConfig(
            cleanName,
            this.workingDefaultHiveJoinMode,
            cleanMembers,
            this.workingAllowNoHive
        )) {
            showSaveFailure();
        } else {
            this.baselineDefaultHiveName = cleanName;
            this.baselineDefaultHiveJoinMode = this.workingDefaultHiveJoinMode;
            this.baselineDefaultHiveMembers = cleanMembers;
            this.baselineAllowNoHive = this.workingAllowNoHive;
            this.defaultHiveNameDirty = false;
            this.defaultHiveMembersDirty = false;
            this.worldHiveTextDirty = false;
        }
    }

    private void mergeWorldHiveBaselineFromServer() {
        String serverName = ClientHiveState.getDefaultHiveName();
        DefaultHiveJoinMode serverJoinMode = ClientHiveState.getDefaultHiveJoinMode();
        String serverMembers = ClientHiveState.getDefaultHiveMembers();
        boolean serverAllowNoHive = ClientHiveState.isAllowNoHive();
        if (!this.defaultHiveNameDirty) {
            this.workingDefaultHiveName = serverName;
        }
        if (this.workingDefaultHiveJoinMode == this.baselineDefaultHiveJoinMode) {
            this.workingDefaultHiveJoinMode = serverJoinMode;
        }
        if (!this.defaultHiveMembersDirty) {
            this.workingDefaultHiveMembers = serverMembers;
        }
        if (this.workingAllowNoHive == this.baselineAllowNoHive) {
            this.workingAllowNoHive = serverAllowNoHive;
        }
        this.baselineDefaultHiveName = serverName;
        this.baselineDefaultHiveJoinMode = serverJoinMode;
        this.baselineDefaultHiveMembers = serverMembers;
        this.baselineAllowNoHive = serverAllowNoHive;
        this.defaultHiveNameDirty = !this.workingDefaultHiveName.equals(serverName);
        this.defaultHiveMembersDirty = !this.workingDefaultHiveMembers.equals(serverMembers);
        this.worldHiveTextDirty = this.defaultHiveNameDirty || this.defaultHiveMembersDirty;
    }

    private int worldHiveChangedFields() {
        int fields = 0;
        if (!this.workingDefaultHiveName.equals(this.baselineDefaultHiveName)) {
            fields |= HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_NAME;
        }
        if (this.workingDefaultHiveJoinMode != this.baselineDefaultHiveJoinMode) {
            fields |= HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_JOIN_MODE;
        }
        if (!this.workingDefaultHiveMembers.equals(this.baselineDefaultHiveMembers)) {
            fields |= HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_MEMBERS;
        }
        if (this.workingAllowNoHive != this.baselineAllowNoHive) {
            fields |= HiveMindUpdateWorldHiveConfigPayload.ALLOW_NO_HIVE;
        }
        return fields;
    }

    private static Component buildConfigureSlotsLabel(HiveSettings settings) {
        return Component.translatable(
            "hivemind.settings.configure_slots",
            settings.syncedInventorySlotCount()
        );
    }

    private void updateConfigureSlotsButtonLabel(HiveSettings settings) {
        if (this.configureSlotsButton != null) {
            this.configureSlotsButton.setMessage(buildConfigureSlotsLabel(settings));
        }
    }

    private void applyMutation(
        UnaryOperator<HiveSettings> localOperator,
        Supplier<HiveMindUpdateSettingsPayload> networkDeltaSupplier
    ) {
        HiveSettings next = localOperator.apply(this.workingSettings).sanitized();
        this.workingSettings = next;
        updateConfigureSlotsButtonLabel(next);

        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.sendSettingsUpdate(networkDeltaSupplier.get());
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

    /**
     * Slider that previews changes live while dragging and dispatches a single network/save update on release.
     */
    private abstract static class DeferredCommitSlider extends AbstractSliderButton {
        private boolean mouseDragging = false;
        private boolean pendingCommit = false;

        protected DeferredCommitSlider(int width, int height, double initialNormalized) {
            super(0, 0, width, height, Component.empty(), initialNormalized);
        }

        boolean isEditing() {
            return this.mouseDragging || this.pendingCommit;
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            this.mouseDragging = true;
            super.onClick(event, doubleClick);
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            super.onRelease(event);
            this.mouseDragging = false;
            commitIfPending();
        }

        @Override
        public void setFocused(boolean focused) {
            super.setFocused(focused);
            if (!focused) {
                this.mouseDragging = false;
                commitIfPending();
            }
        }

        @Override
        protected final void applyValue() {
            onPreviewChanged();
            this.pendingCommit = true;
            if (!this.mouseDragging) {
                commitIfPending();
            }
        }

        void flushPendingOnClose() {
            this.mouseDragging = false;
            commitIfPending();
        }

        private void commitIfPending() {
            if (!this.pendingCommit) {
                return;
            }
            this.pendingCommit = false;
            commitValue();
        }

        protected abstract void onPreviewChanged();

        protected abstract void commitValue();
    }

    private final class AffinitySlider extends DeferredCommitSlider {
        private int displayPercent;

        private AffinitySlider(int width, int height, int initialPercent) {
            super(width, height, Mth.clamp(initialPercent / 100.0D, 0.0D, 1.0D));
            this.displayPercent = Mth.clamp(initialPercent, HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY);
            this.updateMessage();
        }

        private int snappedPercent() {
            return Mth.clamp((int) Math.round(this.value * 100.0D), HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY);
        }

        void syncPercent(int percent) {
            int clamped = Mth.clamp(percent, HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY);
            this.value = Mth.clamp(clamped / 100.0D, 0.0D, 1.0D);
            this.displayPercent = clamped;
            this.updateMessage();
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
        protected void onPreviewChanged() {
            int percent = snappedPercent();
            this.displayPercent = percent;
            updateAffinityDamageIndicator(percent);
        }

        @Override
        protected void commitValue() {
            if (this.displayPercent != HiveMindSettingsScreen.this.workingSettings.affinity()) {
                mutateIntSetting(HiveMindConfig.KEY_AFFINITY, this.displayPercent);
            }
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

    private final class WeightSlider extends DeferredCommitSlider {
        private final String labelKey;
        private final String configKey;
        private final Function<HiveSettings, Float> getter;
        private float displayWeight;

        private WeightSlider(
            int width,
            int height,
            String labelKey,
            String configKey,
            float initialWeight,
            Function<HiveSettings, Float> getter
        ) {
            super(width, height, Mth.clamp(initialWeight / SLIDER_MAX_WEIGHT, 0.0D, 1.0D));
            this.labelKey = labelKey;
            this.configKey = configKey;
            this.getter = getter;
            this.displayWeight = initialWeight;
            this.updateMessage();
        }

        private float snappedWeight() {
            return Math.round((float) (this.value * SLIDER_MAX_WEIGHT) * 10.0F) / 10.0F;
        }

        void syncWeight(float weight) {
            float clamped = Mth.clamp(weight, 0.0F, SLIDER_MAX_WEIGHT);
            this.value = Mth.clamp(clamped / SLIDER_MAX_WEIGHT, 0.0D, 1.0D);
            this.displayWeight = weight;
            this.updateMessage();
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.translatable(this.labelKey, String.format("%.1f", this.displayWeight)));
        }

        @Override
        protected void onPreviewChanged() {
            this.displayWeight = snappedWeight();
        }

        @Override
        protected void commitValue() {
            float current = this.getter.apply(HiveMindSettingsScreen.this.workingSettings);
            if (Math.abs(this.displayWeight - current) > 1.0E-5F) {
                mutateFloatSetting(this.configKey, this.displayWeight);
            }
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

    private final class MobSoundVolumeSlider extends DeferredCommitSlider {
        private int displayPercent;

        private MobSoundVolumeSlider(int width, int height, int initialPercent) {
            super(width, height, Mth.clamp(initialPercent / 100.0D, 0.0D, 1.0D));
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

        void syncPercent(int percent) {
            int clamped = Mth.clamp(
                percent,
                HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME,
                HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME
            );
            this.value = Mth.clamp(clamped / 100.0D, 0.0D, 1.0D);
            this.displayPercent = clamped;
            this.updateMessage();
        }

        @Override
        protected void updateMessage() {
            this.setMessage(Component.translatable("hivemind.settings.shared_mob_sound_volume", this.displayPercent));
        }

        @Override
        protected void onPreviewChanged() {
            this.displayPercent = snappedPercent();
        }

        @Override
        protected void commitValue() {
            if (this.displayPercent != HiveMindSettingsScreen.this.workingSettings.sharedMobSoundVolume()) {
                mutateIntSetting(HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME, this.displayPercent);
            }
        }
    }
}
