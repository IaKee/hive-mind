package net.iakee.hivemind.client.gui;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import com.mojang.blaze3d.platform.InputConstants;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.iakee.hivemind.network.HiveMindUpdateWorldHiveConfigPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Unified custom tabbed window for browsing/observing all Hives, managing the active Hive,
 * and configuring Hive Mind rules without falling back to vanilla OptionsSubScreen chrome.
 */
@Environment(EnvType.CLIENT)
public class HiveMindHubScreen extends HiveMindScreenBase {
    public enum Tab {
        HIVES,
        MY_HIVE,
        SETTINGS
    }

    private enum SettingsPage {
        GENERAL("hivemind.settings.page.general"),
        SHARING("hivemind.settings.page.sharing"),
        SURVIVAL("hivemind.settings.page.survival"),
        WORLD("hivemind.settings.page.world");

        private final String translationKey;

        SettingsPage(String translationKey) {
            this.translationKey = translationKey;
        }

        Component label() {
            return Component.translatable(this.translationKey);
        }
    }

    private static final float SLIDER_MAX_WEIGHT = 5.0F;
    private static final DecimalFormat NUMBER_FORMAT = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.US));
    private static final int COLOR_TAB_ACTIVE_BG = 0xFF233042;
    private static final int COLOR_TAB_ACCENT = 0xFF56B870;
    private static final int COLOR_INSPECTOR_BG = 0xB8181E28;
    private static final int COLOR_ONLINE_DOT = 0xFF4ADE80;
    private static final int COLOR_OFFLINE_DOT = 0xFF6B7280;
    private static final int MY_HIVE_CARD_ROW_HEIGHT = 42;

    private Tab activeTab;
    private @Nullable String selectedHiveId;
    private int inspRectX;
    private int inspRectY;
    private int inspRectW;
    private int inspRectH;
    private boolean inspActive;

    private @Nullable Button tabHivesButton;
    private @Nullable Button tabMyHiveButton;
    private @Nullable Button tabSettingsButton;
    private final Map<SettingsPage, Button> settingsPageButtons = new EnumMap<>(SettingsPage.class);
    private @Nullable BrowserList browserList;
    private @Nullable InspectorMemberList inspectorMemberList;
    private @Nullable MyHiveList myHiveList;
    private @Nullable SettingsList settingsList;
    private double savedBrowserScroll = 0.0D;
    private double savedInspectorScroll = 0.0D;
    private double savedMyHiveScroll = 0.0D;
    private double savedSettingsScroll = 0.0D;

    // Settings tab state
    private HiveSettings workingSettings = HiveSettings.defaults();
    private boolean canEditSharingRules = true;
    private boolean awaitingServerSync = false;
    private boolean lastKnownCanEdit = true;
    private boolean lastKnownCanEditWorldHive = true;
    private boolean lastKnownShowKofi = true;
    private boolean lastKnownSynced = false;
    private boolean lastKnownLockedAdmin = false;
    private boolean lastKnownCanManageCustom = false;
    private boolean lastKnownCanInvite = false;
    private boolean lastKnownServerAdmin = false;
    private boolean lastKnownWorldDefault = false;
    private boolean lastKnownAllowNoHive = true;
    private HivePrivacyMode lastKnownPrivacyMode = HivePrivacyMode.OPEN;
    private HiveSettings lastKnownSettings = HiveSettings.defaults();
    private String lastKnownHiveId = "";
    private List<HiveMindStateSyncPayload.HiveSummary> lastKnownHives = List.of();
    private List<HiveMindStateSyncPayload.InviteSummary> lastKnownInvites = List.of();
    private List<String> lastKnownOutgoing = List.of();
    private List<HiveMindStateSyncPayload.MemberSummary> lastKnownMembers = List.of();
    private List<HiveMindStateSyncPayload.JoinRequestSummary> lastKnownJoinRequests = List.of();
    private String workingDefaultHiveName = HiveMindConfig.DEFAULT_WORLD_HIVE_NAME;
    private DefaultHiveJoinMode workingDefaultHiveJoinMode = DefaultHiveJoinMode.EVERYONE;
    private String workingDefaultHiveMembers = "";
    private boolean workingAllowNoHive = true;
    private boolean workingShowKofiButton = true;
    private boolean worldHiveTextDirty = false;
    private boolean defaultHiveNameDirty = false;
    private boolean defaultHiveMembersDirty = false;
    private String baselineDefaultHiveName = HiveMindConfig.DEFAULT_WORLD_HIVE_NAME;
    private DefaultHiveJoinMode baselineDefaultHiveJoinMode = DefaultHiveJoinMode.EVERYONE;
    private String baselineDefaultHiveMembers = "";
    private boolean baselineAllowNoHive = true;
    private boolean baselineShowKofiButton = true;
    private final Map<String, CycleButton<Boolean>> booleanButtons = new LinkedHashMap<>();
    private final Map<String, CycleButton<HiveMindConfig.MultiMemberScalingMode>> scalingModeButtons = new LinkedHashMap<>();
    private @Nullable CycleButton<Boolean> visitorToastsButton;
    private @Nullable CycleButton<Boolean> showKofiToggleButton;
    private @Nullable CycleButton<HiveInvitePermission> invitePermissionButton;
    private @Nullable EditBox defaultHiveNameBox;
    private @Nullable CycleButton<DefaultHiveJoinMode> defaultHiveJoinModeButton;
    private @Nullable EditBox defaultHiveMembersBox;
    private @Nullable CycleButton<Boolean> allowNoHiveButton;
    private @Nullable Button applyWorldHiveButton;
    private @Nullable Button configureSlotsButton;
    private @Nullable CompactTextWidget affinityDamageIndicator;
    private @Nullable CycleButton<Boolean> mainHandButton;
    private @Nullable CycleButton<Boolean> wipeCreativeButton;
    private @Nullable CycleButton<HiveMindConfig.MobSoundFilter> mobSoundFilterButton;
    private @Nullable WeightSlider hungerSlider;
    private @Nullable WeightSlider xpSlider;
    private @Nullable MobSoundVolumeSlider mobSoundVolumeSlider;
    private @Nullable AffinitySlider affinitySlider;
    private SettingsPage activeSettingsPage = SettingsPage.GENERAL;

    private @Nullable String pendingTargetHiveId;
    private boolean pendingFromInvite;
    private int contentTop;

    public HiveMindHubScreen(@Nullable Screen parent) {
        this(resolveDefaultTab(), parent);
    }

    public HiveMindHubScreen(Tab initialTab, @Nullable Screen parent) {
        super(Component.translatable("hivemind.settings.title"), parent);
        this.activeTab = resolveValidTab(initialTab);
    }

    private static Tab resolveDefaultTab() {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientHiveState.isInWorld(mc)) {
            return Tab.SETTINGS;
        }
        if (ClientHiveState.isInHive() && !ClientHiveState.isWorldDefault()) {
            return Tab.MY_HIVE;
        }
        return Tab.HIVES;
    }

    private static Tab resolveValidTab(Tab requested) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientHiveState.isInWorld(mc) || !ClientHiveState.isSynced()) {
            return Tab.SETTINGS;
        }
        if (requested == Tab.SETTINGS && !ClientHiveState.isServerAdmin()) {
            return ClientHiveState.isInHive() && !ClientHiveState.isWorldDefault() ? Tab.MY_HIVE : Tab.HIVES;
        }
        return requested;
    }

    public Tab getActiveTab() {
        return this.activeTab;
    }

    public void switchTab(Tab tab) {
        Tab resolved = resolveValidTab(tab);
        if (this.activeTab == resolved) {
            return;
        }
        flushPendingSliders();
        this.activeTab = resolved;
        this.rebuildWidgets();
    }

    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        // BrowserList clicks trigger rebuildWidgets(); ignore ContainerEventHandler restoring focus to the discarded list.
        if (listener instanceof BrowserList && listener != this.browserList) {
            return;
        }
        super.setFocused(listener);
    }

    @Override
    protected Component getSubtitle() {
        if (!ClientHiveState.isInWorld(this.minecraft)) {
            return Component.translatable("hivemind.slots.local_scope");
        }
        return ClientHiveState.isInHive()
            ? Component.translatable("hivemind.gui.groups.current", ClientHiveState.getCurrentHiveDisplayName())
            : Component.translatable("hivemind.gui.groups.current_solo");
    }

    @Override
    protected void init() {
        if (this.browserList != null) {
            this.savedBrowserScroll = this.browserList.scrollAmount();
        }
        if (this.inspectorMemberList != null) {
            this.savedInspectorScroll = this.inspectorMemberList.scrollAmount();
        }
        if (this.myHiveList != null) {
            this.savedMyHiveScroll = this.myHiveList.scrollAmount();
        }
        if (this.settingsList != null) {
            this.savedSettingsScroll = this.settingsList.scrollAmount();
        }
        super.init();
        configurePanel(440, 300, 8, 8);

        this.activeTab = resolveValidTab(this.activeTab);
        captureUiStateSnapshot();
        clearSettingsWidgetRefs();

        int innerX = this.panelLeft + 8;
        int innerW = this.panelWidth - 16;
        int tabY = headerBottom() + 4;
        int tabH = CONTROL_HEIGHT;
        int tabGap = 4;
        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);
        boolean hiveTabsActive = inWorld && ClientHiveState.isSynced();
        boolean showSettingsTab = !inWorld || !ClientHiveState.isSynced() || ClientHiveState.isServerAdmin();
        int tabCount = showSettingsTab ? 3 : 2;
        int tabW = (innerW - tabGap * (tabCount - 1)) / tabCount;

        this.tabHivesButton = Button.builder(Component.translatable("hivemind.gui.tab.hives"), btn -> switchTab(Tab.HIVES))
            .bounds(innerX, tabY, tabW, tabH)
            .build();
        this.tabHivesButton.active = hiveTabsActive;
        if (!inWorld) {
            this.tabHivesButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.manage_hives.join_first")));
        } else if (!ClientHiveState.isSynced()) {
            this.tabHivesButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.server_unsynced_notice")));
        }
        this.addRenderableWidget(this.tabHivesButton);

        this.tabMyHiveButton = Button.builder(Component.translatable("hivemind.gui.tab.my_hive"), btn -> switchTab(Tab.MY_HIVE))
            .bounds(innerX + tabW + tabGap, tabY, tabW, tabH)
            .build();
        this.tabMyHiveButton.active = hiveTabsActive;
        if (!inWorld) {
            this.tabMyHiveButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.manage_hives.join_first")));
        } else if (!ClientHiveState.isSynced()) {
            this.tabMyHiveButton.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.server_unsynced_notice")));
        }
        this.addRenderableWidget(this.tabMyHiveButton);

        this.tabSettingsButton = null;
        if (showSettingsTab) {
            int thirdW = innerW - (tabW + tabGap) * 2;
            this.tabSettingsButton = Button.builder(Component.translatable("hivemind.gui.tab.settings"), btn -> switchTab(Tab.SETTINGS))
                .bounds(innerX + (tabW + tabGap) * 2, tabY, thirdW, tabH)
                .build();
            this.addRenderableWidget(this.tabSettingsButton);
        }

        this.contentTop = tabY + tabH + CONTROL_GAP;
        int footerY = footerTop(CONTROL_HEIGHT);
        int contentBottom = footerY - CONTROL_GAP;
        int contentHeight = Math.max(32, contentBottom - this.contentTop);

        this.inspActive = false;
        this.browserList = null;
        this.inspectorMemberList = null;
        this.myHiveList = null;
        this.settingsList = null;

        switch (this.activeTab) {
            case HIVES -> buildHivesTab(innerX, this.contentTop, innerW, contentHeight);
            case MY_HIVE -> buildMyHiveTab(innerX, this.contentTop, innerW, contentHeight);
            case SETTINGS -> buildSettingsTab(innerX, this.contentTop, innerW, contentHeight);
        }

        buildFooter(innerX, footerY, innerW);
    }

    private void buildFooter(int innerX, int footerY, int innerW) {
        List<Button> footerButtons = new ArrayList<>();
        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);
        boolean lockedAdmin = ClientHiveState.isLockedInAdminTeam();

        if (inWorld && this.activeTab != Tab.SETTINGS) {
            Button createBtn = Button.builder(
                    Component.translatable("hivemind.gui.create_hive"),
                    btn -> {
                        if (this.minecraft != null) {
                            this.minecraft.gui.setScreen(new HiveMindCreateHiveScreen(this, this));
                        }
                    }
                )
                .build();
            createBtn.active = !lockedAdmin;
            if (lockedAdmin) {
                createBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            footerButtons.add(createBtn);
        }

        if (this.activeTab == Tab.SETTINGS) {
            Button resetBtn = Button.builder(Component.translatable("hivemind.settings.reset"), btn -> resetSettingsToDefaults())
                .build();
            resetBtn.active = canResetSettings();
            footerButtons.add(resetBtn);
        }

        if (ClientHiveState.isShowKofiButton()) {
            footerButtons.add(ClientHiveActions.createKofiButton(this, 0, footerY, 80, CONTROL_HEIGHT));
        }

        footerButtons.add(
            Button.builder(CommonComponents.GUI_DONE, btn -> this.onClose()).build()
        );

        int count = footerButtons.size();
        int gap = 6;
        int totalGap = gap * Math.max(0, count - 1);
        int eachW = (innerW - totalGap) / Math.max(1, count);
        int x = innerX;
        for (int i = 0; i < count; i++) {
            int w = (i == count - 1) ? (innerX + innerW - x) : eachW;
            Button btn = footerButtons.get(i);
            btn.setPosition(x, footerY);
            btn.setSize(w, CONTROL_HEIGHT);
            this.addRenderableWidget(btn);
            x += w + gap;
        }
    }

    // -------------------------------------------------------------------------
    // Tab 1: Hives Browser + Observer Inspector
    // -------------------------------------------------------------------------

    private void buildHivesTab(int innerX, int top, int innerW, int height) {
        ensureValidSelectedHive();
        int gap = PANEL_INSET;
        int listW = (innerW - gap) * 44 / 100;
        int inspW = innerW - listW - gap;

        this.browserList = new BrowserList(this.minecraft, listW, height, top, TWO_LINE_CARD_ROW_HEIGHT);
        this.browserList.setX(innerX);
        this.browserList.replaceEntryItems(buildBrowserEntries());
        this.addRenderableWidget(this.browserList);
        this.browserList.setScrollAmount(this.savedBrowserScroll);

        this.inspRectX = innerX + listW + gap;
        this.inspRectY = top;
        this.inspRectW = inspW;
        this.inspRectH = height;
        this.inspActive = true;

        buildInspectorControls();
    }

    private void ensureValidSelectedHive() {
        List<HiveMindStateSyncPayload.HiveSummary> hives = ClientHiveState.getHives();
        List<HiveMindStateSyncPayload.InviteSummary> invites = ClientHiveState.getPendingInvites();
        if (this.selectedHiveId != null) {
            for (var h : hives) {
                if (this.selectedHiveId.equals(h.hiveId())) {
                    return;
                }
            }
            for (var inv : invites) {
                if (this.selectedHiveId.equals(inv.hiveId())) {
                    return;
                }
            }
        }
        if (!invites.isEmpty()) {
            this.selectedHiveId = invites.get(0).hiveId();
            return;
        }
        if (ClientHiveState.isInHive()) {
            for (var h : hives) {
                if (h.isCurrent()) {
                    this.selectedHiveId = h.hiveId();
                    return;
                }
            }
        }
        if (!hives.isEmpty()) {
            this.selectedHiveId = hives.get(0).hiveId();
        } else {
            this.selectedHiveId = null;
        }
    }

    private void selectHiveForInspection(String hiveId) {
        selectHiveForInspection(hiveId, false);
    }

    private void selectHiveForInspection(String hiveId, boolean activateIfSelected) {
        if (Objects.equals(this.selectedHiveId, hiveId)) {
            if (activateIfSelected) {
                triggerSelectedHiveRowAction(hiveId);
            }
            return;
        }
        this.selectedHiveId = hiveId;
        this.savedInspectorScroll = 0.0D;
        this.rebuildWidgets();
        if (this.browserList != null) {
            this.setFocused(this.browserList);
        }
    }

    private void triggerSelectedHiveRowAction(String hiveId) {
        if (ClientHiveState.isLockedInAdminTeam()) {
            return;
        }
        HiveMindStateSyncPayload.@Nullable InviteSummary invite = findSelectedInvite();
        if (invite != null && hiveId.equals(invite.hiveId())) {
            triggerDeparture(invite.hiveId(), true, () -> ClientHiveActions.acceptInvite(invite.hiveId()));
            return;
        }
        HiveMindStateSyncPayload.@Nullable HiveSummary summary = ClientHiveState.getHiveSummary(hiveId);
        if (summary == null || summary.isCurrent()) {
            return;
        }
        if (!summary.managed()) {
            if (ClientHiveState.isServerAdmin()) {
                triggerDeparture(summary.hiveId(), false, () -> ClientHiveActions.joinHive(summary.hiveId(), ""));
            }
            return;
        }
        if (summary.privacyMode() == HivePrivacyMode.INVITE_ONLY) {
            if (!ClientHiveState.hasOutgoingJoinRequest(summary.hiveId())) {
                ClientHiveActions.runDeparture(this.minecraft, this, () -> ClientHiveActions.requestJoin(summary.hiveId()));
            }
        } else if (summary.privacyMode() == HivePrivacyMode.PASSWORD) {
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new HiveMindPasswordScreen(this, this, summary));
            }
        } else {
            triggerDeparture(summary.hiveId(), false, () -> ClientHiveActions.joinHive(summary.hiveId(), ""));
        }
    }

    private void buildInspectorControls() {
        HiveMindStateSyncPayload.@Nullable HiveSummary summary = findSelectedSummary();
        HiveMindStateSyncPayload.@Nullable InviteSummary invite = findSelectedInvite();
        if (summary == null && invite == null) {
            return;
        }
        boolean compact = this.inspRectH < 115;
        int pad = 5;
        int headerH = compact ? 24 : 34;
        int btnH = 18;
        int btnW = this.inspRectW - pad * 2;
        boolean hasInviteBanner = invite != null && (summary == null || !summary.isCurrent());
        boolean stackedPasswordActions = !hasInviteBanner
            && summary != null
            && !summary.isCurrent()
            && summary.managed()
            && summary.privacyMode() == HivePrivacyMode.PASSWORD
            && btnW < 165;
        int btnAreaH = (stackedPasswordActions ? btnH * 2 + 4 : btnH) + pad;
        int memberListY = this.inspRectY + headerH;
        int memberListH = Math.max(20, this.inspRectH - headerH - btnAreaH);

        this.inspectorMemberList = new InspectorMemberList(this.minecraft, this.inspRectW - pad * 2, memberListH, memberListY, 15);
        this.inspectorMemberList.setX(this.inspRectX + pad);
        if (summary != null) {
            if (summary.members().isEmpty()) {
                this.inspectorMemberList.addEntryItem(new InspectorInfoEntry(Component.translatable("hivemind.gui.inspector.no_members")));
            } else {
                for (HiveMindStateSyncPayload.MemberSummary m : summary.members()) {
                    this.inspectorMemberList.addEntryItem(new InspectorMemberEntry(m));
                }
            }
        } else if (invite != null) {
            String leaderText = invite.leaderName().isBlank() ? "-" : invite.leaderName();
            this.inspectorMemberList.addEntryItem(new InspectorInfoEntry(Component.translatable("hivemind.gui.leader_label", leaderText)));
        }
        this.addRenderableWidget(this.inspectorMemberList);
        this.inspectorMemberList.setScrollAmount(this.savedInspectorScroll);

        int btnY = this.inspRectY + this.inspRectH - btnH - 4;
        int btnX = this.inspRectX + pad;
        boolean lockedAdmin = ClientHiveState.isLockedInAdminTeam();

        if (hasInviteBanner) {
            int half = (btnW - 4) / 2;
            Button acceptBtn = Button.builder(
                    Component.translatable("hivemind.gui.invite.accept"),
                    btn -> triggerDeparture(invite.hiveId(), true, () -> ClientHiveActions.acceptInvite(invite.hiveId()))
                )
                .bounds(btnX, btnY, half, btnH)
                .build();
            acceptBtn.active = !lockedAdmin;
            if (lockedAdmin) {
                acceptBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            this.addRenderableWidget(acceptBtn);

            Button declineBtn = Button.builder(
                    Component.translatable("hivemind.gui.invite.decline"),
                    btn -> ClientHiveActions.declineInvite(invite.hiveId())
                )
                .bounds(btnX + half + 4, btnY, btnW - half - 4, btnH)
                .build();
            this.addRenderableWidget(declineBtn);
            return;
        }

        if (summary == null) {
            return;
        }

        if (summary.isCurrent()) {
            boolean canLeave = ClientHiveState.canLeaveCurrentHive();
            if (canLeave) {
                int half = (btnW - 4) / 2;
                this.addRenderableWidget(
                    Button.builder(Component.translatable("hivemind.gui.tab.my_hive"), btn -> switchTab(Tab.MY_HIVE))
                        .bounds(btnX, btnY, half, btnH)
                        .build()
                );
                Button leaveBtn = Button.builder(
                        Component.translatable("hivemind.gui.leave_short"),
                        btn -> ClientHiveActions.confirmLeave(this.minecraft, this)
                    )
                    .bounds(btnX + half + 4, btnY, btnW - half - 4, btnH)
                    .build();
                leaveBtn.active = !lockedAdmin;
                if (lockedAdmin) {
                    leaveBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
                }
                this.addRenderableWidget(leaveBtn);
            } else {
                this.addRenderableWidget(
                    Button.builder(Component.translatable("hivemind.gui.tab.my_hive"), btn -> switchTab(Tab.MY_HIVE))
                        .bounds(btnX, btnY, btnW, btnH)
                        .build()
                );
            }
            return;
        }

        if (!summary.managed()) {
            Button joinBtn = Button.builder(
                    Component.translatable("hivemind.gui.join"),
                    btn -> triggerDeparture(summary.hiveId(), false, () -> ClientHiveActions.joinHive(summary.hiveId(), ""))
                )
                .bounds(btnX, btnY, btnW, btnH)
                .build();
            joinBtn.active = !lockedAdmin && ClientHiveState.isServerAdmin();
            if (!ClientHiveState.isServerAdmin()) {
                joinBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.error.unmanaged_team", summary.displayName())));
            }
            this.addRenderableWidget(joinBtn);
            return;
        }

        if (summary.privacyMode() == HivePrivacyMode.INVITE_ONLY) {
            boolean alreadyRequested = ClientHiveState.hasOutgoingJoinRequest(summary.hiveId());
            Button reqBtn = Button.builder(
                    Component.translatable(alreadyRequested ? "hivemind.gui.request_pending" : "hivemind.gui.request_to_join"),
                    btn -> ClientHiveActions.runDeparture(this.minecraft, this, () -> ClientHiveActions.requestJoin(summary.hiveId()))
                )
                .bounds(btnX, btnY, btnW, btnH)
                .build();
            reqBtn.active = !lockedAdmin && !alreadyRequested;
            if (lockedAdmin) {
                reqBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            this.addRenderableWidget(reqBtn);
        } else if (summary.privacyMode() == HivePrivacyMode.PASSWORD) {
            boolean alreadyRequested = ClientHiveState.hasOutgoingJoinRequest(summary.hiveId());
            int pwdX = btnX;
            int pwdY = stackedPasswordActions ? btnY - btnH - 4 : btnY;
            int pwdW = stackedPasswordActions ? btnW : (btnW - 4) * 58 / 100;
            int reqX = stackedPasswordActions ? btnX : btnX + pwdW + 4;
            int reqY = btnY;
            int reqW = stackedPasswordActions ? btnW : btnW - pwdW - 4;

            Button joinPwdBtn = Button.builder(
                    Component.translatable("hivemind.gui.enter_password"),
                    btn -> {
                        if (this.minecraft != null) {
                            this.minecraft.gui.setScreen(new HiveMindPasswordScreen(this, this, summary));
                        }
                    }
                )
                .bounds(pwdX, pwdY, pwdW, btnH)
                .build();
            joinPwdBtn.active = !lockedAdmin;
            if (lockedAdmin) {
                joinPwdBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            this.addRenderableWidget(joinPwdBtn);

            Button reqBtn = Button.builder(
                    Component.translatable(alreadyRequested ? "hivemind.gui.requested_short" : "hivemind.gui.request_short"),
                    btn -> ClientHiveActions.runDeparture(this.minecraft, this, () -> ClientHiveActions.requestJoin(summary.hiveId()))
                )
                .bounds(reqX, reqY, reqW, btnH)
                .build();
            reqBtn.active = !lockedAdmin && !alreadyRequested;
            if (lockedAdmin) {
                reqBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            this.addRenderableWidget(reqBtn);
        } else {
            Button joinBtn = Button.builder(
                    Component.translatable("hivemind.gui.join_now"),
                    btn -> triggerDeparture(summary.hiveId(), false, () -> ClientHiveActions.joinHive(summary.hiveId(), ""))
                )
                .bounds(btnX, btnY, btnW, btnH)
                .build();
            joinBtn.active = !lockedAdmin;
            if (lockedAdmin) {
                joinBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            this.addRenderableWidget(joinBtn);
        }
    }

    private HiveMindStateSyncPayload.@Nullable HiveSummary findSelectedSummary() {
        if (this.selectedHiveId == null) {
            return null;
        }
        return ClientHiveState.getHiveSummary(this.selectedHiveId);
    }

    private HiveMindStateSyncPayload.@Nullable InviteSummary findSelectedInvite() {
        if (this.selectedHiveId == null) {
            return null;
        }
        for (var inv : ClientHiveState.getPendingInvites()) {
            if (this.selectedHiveId.equals(inv.hiveId())) {
                return inv;
            }
        }
        return null;
    }

    private void triggerDeparture(String targetHiveId, boolean fromInvite, Runnable action) {
        this.pendingTargetHiveId = targetHiveId;
        this.pendingFromInvite = fromInvite;
        ClientHiveActions.runDeparture(this.minecraft, this, action);
    }

    // -------------------------------------------------------------------------
    // Tab 2: My Hive (Custom Hive or Global Hive or Solo card)
    // -------------------------------------------------------------------------

    private void buildMyHiveTab(int innerX, int top, int innerW, int height) {
        boolean inHive = ClientHiveState.isInHive();
        boolean isGlobal = ClientHiveState.isWorldDefault();
        boolean lockedAdmin = ClientHiveState.isLockedInAdminTeam();

        if (!inHive) {
            HiveMindStateSyncPayload.@Nullable HiveSummary globalSummary = ClientHiveState.getHiveSummary(HiveMindData.DEFAULT_HIVE_ID);
            int btnY = top + 36;
            int btnW = Math.min(200, innerW - 20);
            int btnX = innerX + (innerW - btnW) / 2;

            Button createBtn = Button.builder(
                    Component.translatable("hivemind.gui.create_hive"),
                    btn -> {
                        if (this.minecraft != null) {
                            this.minecraft.gui.setScreen(new HiveMindCreateHiveScreen(this, this));
                        }
                    }
                )
                .bounds(btnX, btnY, btnW, 20)
                .build();
            createBtn.active = !lockedAdmin;
            this.addRenderableWidget(createBtn);

            if (globalSummary != null) {
                Button joinGlobalBtn = Button.builder(
                        Component.translatable("hivemind.gui.join_global_hive", globalSummary.displayName()),
                        btn -> triggerDeparture(
                            HiveMindData.DEFAULT_HIVE_ID,
                            false,
                            () -> ClientHiveActions.joinHive(HiveMindData.DEFAULT_HIVE_ID, "")
                        )
                    )
                    .bounds(btnX, btnY + 26, btnW, 20)
                    .build();
                joinGlobalBtn.active = !lockedAdmin;
                this.addRenderableWidget(joinGlobalBtn);
            }
            return;
        }

        int btnY = top;
        int btnH = CONTROL_HEIGHT;
        int gap = 5;
        boolean stackedActions = innerW < 360;
        int thirdW = stackedActions ? (innerW - gap) / 2 : (innerW - gap * 2) / 3;
        int secondX = innerX + thirdW + gap;
        int thirdX = stackedActions ? innerX : innerX + (thirdW + gap) * 2;
        int thirdY = stackedActions ? btnY + btnH + gap : btnY;
        int lastW = stackedActions ? innerW : innerW - (thirdW + gap) * 2;
        int actionAreaHeight = stackedActions ? btnH * 2 + gap : btnH;

        if (isGlobal) {
            boolean showRulesBtn = ClientHiveState.isServerAdmin();
            if (showRulesBtn) {
                Button createBtn = Button.builder(
                        Component.translatable("hivemind.gui.create_hive"),
                        btn -> {
                            if (this.minecraft != null) {
                                this.minecraft.gui.setScreen(new HiveMindCreateHiveScreen(this, this));
                            }
                        }
                    )
                    .bounds(innerX, btnY, thirdW, btnH)
                    .build();
                createBtn.active = !lockedAdmin;
                this.addRenderableWidget(createBtn);

                this.addRenderableWidget(
                    Button.builder(Component.translatable("hivemind.gui.sharing_settings"), btn -> switchTab(Tab.SETTINGS))
                        .bounds(secondX, btnY, thirdW, btnH)
                        .build()
                );

                Button leaveBtn = Button.builder(
                        Component.translatable("hivemind.gui.leave_hive"),
                        btn -> ClientHiveActions.confirmLeave(this.minecraft, this)
                    )
                    .bounds(thirdX, thirdY, lastW, btnH)
                    .build();
                leaveBtn.active = !lockedAdmin && ClientHiveState.canLeaveCurrentHive();
                if (!ClientHiveState.isAllowNoHive()) {
                    leaveBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.error.no_hive_disabled")));
                }
                this.addRenderableWidget(leaveBtn);
            } else {
                actionAreaHeight = btnH;
                int halfW = (innerW - gap) / 2;
                Button createBtn = Button.builder(
                        Component.translatable("hivemind.gui.create_hive"),
                        btn -> {
                            if (this.minecraft != null) {
                                this.minecraft.gui.setScreen(new HiveMindCreateHiveScreen(this, this));
                            }
                        }
                    )
                    .bounds(innerX, btnY, halfW, btnH)
                    .build();
                createBtn.active = !lockedAdmin;
                this.addRenderableWidget(createBtn);

                Button leaveBtn = Button.builder(
                        Component.translatable("hivemind.gui.leave_hive"),
                        btn -> ClientHiveActions.confirmLeave(this.minecraft, this)
                    )
                    .bounds(innerX + halfW + gap, btnY, innerW - halfW - gap, btnH)
                    .build();
                leaveBtn.active = !lockedAdmin && ClientHiveState.canLeaveCurrentHive();
                if (!ClientHiveState.isAllowNoHive()) {
                    leaveBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.error.no_hive_disabled")));
                }
                this.addRenderableWidget(leaveBtn);
            }
        } else {
            boolean canInvite = ClientHiveState.canManageJoinRequests(this.minecraft);
            boolean canManageMeta = ClientHiveState.canManageCurrentCustomHive(this.minecraft);

            Button inviteBtn = Button.builder(
                    Component.translatable("hivemind.gui.invite.button"),
                    btn -> {
                        if (this.minecraft != null) {
                            this.minecraft.gui.setScreen(new HiveMindInviteScreen(this));
                        }
                    }
                )
                .bounds(innerX, btnY, thirdW, btnH)
                .build();
            inviteBtn.active = canInvite;
            if (!canInvite) {
                inviteBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.error.invite_not_allowed")));
            }
            this.addRenderableWidget(inviteBtn);

            Button metaBtn = Button.builder(
                    Component.translatable("hivemind.gui.manage_meta.button"),
                    btn -> {
                        if (this.minecraft != null) {
                            this.minecraft.gui.setScreen(new HiveMindManageHiveScreen(this, this));
                        }
                    }
                )
                .bounds(secondX, btnY, thirdW, btnH)
                .build();
            metaBtn.active = canManageMeta;
            if (!canManageMeta) {
                metaBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.error.not_leader")));
            }
            this.addRenderableWidget(metaBtn);

            Button leaveBtn = Button.builder(
                    Component.translatable("hivemind.gui.leave_hive"),
                    btn -> ClientHiveActions.confirmLeave(this.minecraft, this)
                )
                .bounds(thirdX, thirdY, lastW, btnH)
                .build();
            leaveBtn.active = !lockedAdmin;
            if (lockedAdmin) {
                leaveBtn.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
            }
            this.addRenderableWidget(leaveBtn);
        }

        int listTop = btnY + actionAreaHeight + 4;
        int listH = Math.max(24, height - (actionAreaHeight + 4));
        this.myHiveList = new MyHiveList(this.minecraft, innerW, listH, listTop, MY_HIVE_CARD_ROW_HEIGHT);
        this.myHiveList.setX(innerX);
        this.myHiveList.replaceEntryItems(buildMyHiveEntries());
        this.addRenderableWidget(this.myHiveList);
        this.myHiveList.setScrollAmount(this.savedMyHiveScroll);
    }

    private List<HiveBrowserRow> buildBrowserEntries() {
        List<HiveBrowserRow> entries = new ArrayList<>();
        for (HiveMindStateSyncPayload.InviteSummary invite : ClientHiveState.getPendingInvites()) {
            entries.add(new HiveBrowserRow(
                invite.hiveId(),
                invite.displayName(),
                HivePrivacyMode.INVITE_ONLY,
                invite.leaderName(),
                0,
                0,
                false,
                true,
                true,
                Objects.equals(this.selectedHiveId, invite.hiveId())
            ));
        }
        for (HiveMindStateSyncPayload.HiveSummary hive : ClientHiveState.getHives()) {
            entries.add(new HiveBrowserRow(
                hive.hiveId(),
                hive.displayName(),
                hive.privacyMode(),
                hive.leaderName(),
                hive.onlineCount(),
                hive.totalCount(),
                hive.isCurrent(),
                false,
                hive.managed(),
                Objects.equals(this.selectedHiveId, hive.hiveId())
            ));
        }
        return entries;
    }

    private List<MyHiveEntry> buildMyHiveEntries() {
        List<MyHiveEntry> entries = new ArrayList<>();
        boolean isGlobal = ClientHiveState.isWorldDefault();
        HiveSettings settings = ClientHiveState.getCurrentHiveSettings().sanitized();
        HiveMindStateSyncPayload.HiveSummary current = ClientHiveState.getHiveSummary(ClientHiveState.getCurrentHiveId());
        int online = current != null ? current.onlineCount() : countOnlineMembers();
        int total = current != null ? current.totalCount() : ClientHiveState.getCurrentMembers().size();
        Component access = isGlobal
            ? Component.translatable("hivemind.gui.world_default_tag")
            : Component.translatable(ClientHiveState.getCurrentPrivacyMode().translationKey());
        entries.add(new MyHiveSummaryRow(
            Component.translatable("hivemind.gui.summary.overview"),
            Component.translatable("hivemind.gui.summary.overview_line", online, total, access, settings.affinity()),
            COLOR_TEXT_GOLD
        ));
        entries.add(new MyHiveSummaryRow(
            Component.translatable("hivemind.gui.summary.inventory"),
            Component.literal(buildInventorySummary(settings)),
            COLOR_TEXT_ACCENT
        ));
        entries.add(new MyHiveSummaryRow(
            Component.translatable("hivemind.gui.summary.progression"),
            Component.literal(buildProgressionSummary(settings)),
            0xFF93C5FD
        ));
        entries.add(new MyHiveSummaryRow(
            Component.translatable("hivemind.gui.summary.world"),
            Component.literal(buildWorldSummary(settings)),
            0xFFC4B5FD
        ));
        boolean canHandleRequests = !isGlobal && ClientHiveState.canManageJoinRequests(this.minecraft);
        if (canHandleRequests) {
            for (HiveMindStateSyncPayload.JoinRequestSummary req : ClientHiveState.getPendingJoinRequests()) {
                entries.add(new MyHiveRequestRow(req));
            }
        }
        UUID selfUuid = this.minecraft != null && this.minecraft.player != null ? this.minecraft.player.getUUID() : null;
        boolean canManageMembers = !isGlobal && ClientHiveState.canManageCurrentCustomHive(this.minecraft);
        for (HiveMindStateSyncPayload.MemberSummary member : ClientHiveState.getCurrentMembers()) {
            boolean isSelf = selfUuid != null && selfUuid.equals(member.uuid());
            entries.add(new MyHiveMemberRow(member, isSelf, canManageMembers));
        }
        return entries;
    }

    private int countOnlineMembers() {
        int count = 0;
        for (HiveMindStateSyncPayload.MemberSummary member : ClientHiveState.getCurrentMembers()) {
            if (member.online()) {
                count++;
            }
        }
        return count;
    }

    private String buildInventorySummary(HiveSettings settings) {
        List<String> active = new ArrayList<>();
        int slots = Long.bitCount(settings.syncedInventorySlotsMask());
        if (slots > 0) {
            active.add(Component.translatable("hivemind.gui.summary.inventory_slots", slots).getString());
        }
        if (settings.syncHelmet() || settings.syncChestplate() || settings.syncLeggings() || settings.syncBoots()) {
            active.add(Component.translatable("hivemind.gui.summary.armor").getString());
        }
        if (settings.syncMainHand() || settings.syncOffHand()) {
            active.add(Component.translatable("hivemind.gui.summary.hands").getString());
        }
        if (settings.sharedStorage()) {
            active.add(Component.translatable("hivemind.gui.summary.storage").getString());
        }
        return joinSummary(active);
    }

    private String buildProgressionSummary(HiveSettings settings) {
        List<String> active = new ArrayList<>();
        if (settings.hungerWeight() > 0.0F) {
            active.add(Component.translatable("hivemind.gui.summary.hunger", NUMBER_FORMAT.format(settings.hungerWeight())).getString());
        }
        if (settings.xpWeight() > 0.0F) {
            active.add(Component.translatable("hivemind.gui.summary.xp", NUMBER_FORMAT.format(settings.xpWeight())).getString());
        }
        if (settings.syncEffects()) {
            active.add(Component.translatable("hivemind.settings.sync_effects").getString());
        }
        if (settings.syncAdvancements()) {
            active.add(Component.translatable("hivemind.settings.sync_advancements").getString());
        }
        return joinSummary(active);
    }

    private String buildWorldSummary(HiveSettings settings) {
        List<String> active = new ArrayList<>();
        if (settings.sharedKnockback()) {
            active.add(Component.translatable("hivemind.settings.shared_knockback").getString());
        }
        if (settings.sharedEnderPearl()) {
            active.add(Component.translatable("hivemind.settings.shared_ender_pearl").getString());
        }
        if (settings.sharedPortals()) {
            active.add(Component.translatable("hivemind.settings.shared_portals").getString());
        }
        if (settings.sharedMobSounds() || settings.sharedCaveSounds()) {
            active.add(Component.translatable("hivemind.gui.summary.audio").getString());
        }
        return joinSummary(active);
    }

    private String joinSummary(List<String> active) {
        return active.isEmpty()
            ? Component.translatable("hivemind.gui.summary.none").getString()
            : String.join(" · ", active);
    }

    // -------------------------------------------------------------------------
    // Tab 3: Settings (Custom Styled Scrollable List replacing OptionsSubScreen)
    // -------------------------------------------------------------------------

    private void clearSettingsWidgetRefs() {
        this.settingsPageButtons.clear();
        this.booleanButtons.clear();
        this.scalingModeButtons.clear();
        this.visitorToastsButton = null;
        this.showKofiToggleButton = null;
        this.invitePermissionButton = null;
        this.defaultHiveNameBox = null;
        this.defaultHiveJoinModeButton = null;
        this.defaultHiveMembersBox = null;
        this.allowNoHiveButton = null;
        this.applyWorldHiveButton = null;
        this.configureSlotsButton = null;
        this.affinityDamageIndicator = null;
        this.mainHandButton = null;
        this.wipeCreativeButton = null;
        this.mobSoundFilterButton = null;
        this.hungerSlider = null;
        this.xpSlider = null;
        this.mobSoundVolumeSlider = null;
        this.affinitySlider = null;
    }

    private void buildSettingsTab(int innerX, int top, int innerW, int height) {
        boolean inWorld = ClientHiveState.isInWorld(this.minecraft);
        boolean synced = ClientHiveState.isSynced();
        if (inWorld && synced) {
            this.workingSettings = ClientHiveState.getCurrentHiveSettings();
            this.canEditSharingRules = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
            this.awaitingServerSync = false;
            this.workingDefaultHiveName = ClientHiveState.getDefaultHiveName();
            this.workingDefaultHiveJoinMode = ClientHiveState.getDefaultHiveJoinMode();
            this.workingDefaultHiveMembers = ClientHiveState.getDefaultHiveMembers();
            this.workingAllowNoHive = ClientHiveState.isAllowNoHive();
            this.workingShowKofiButton = ClientHiveState.isShowKofiButton();
        } else if (inWorld) {
            this.workingSettings = HiveSettings.defaults();
            this.canEditSharingRules = false;
            this.awaitingServerSync = true;
            this.workingDefaultHiveName = HiveMindConfig.DEFAULT_WORLD_HIVE_NAME;
            this.workingDefaultHiveJoinMode = DefaultHiveJoinMode.EVERYONE;
            this.workingDefaultHiveMembers = "";
            this.workingAllowNoHive = true;
            this.workingShowKofiButton = HiveMindConfig.isShowKofiButtonEnabled();
        } else {
            this.workingSettings = HiveMindConfig.toHiveSettings();
            this.canEditSharingRules = true;
            this.awaitingServerSync = false;
            this.workingDefaultHiveName = HiveMindConfig.getDefaultHiveName();
            this.workingDefaultHiveJoinMode = HiveMindConfig.getDefaultHiveJoinMode();
            this.workingDefaultHiveMembers = HiveMindConfig.getDefaultHiveMembers();
            this.workingAllowNoHive = HiveMindConfig.isAllowNoHive();
            this.workingShowKofiButton = HiveMindConfig.isShowKofiButtonEnabled();
        }
        this.lastKnownCanEdit = this.canEditSharingRules;
        this.lastKnownCanEditWorldHive = canEditGlobalControls();
        this.lastKnownHiveId = ClientHiveState.getCurrentHiveId();
        this.worldHiveTextDirty = false;
        this.defaultHiveNameDirty = false;
        this.defaultHiveMembersDirty = false;
        this.baselineDefaultHiveName = this.workingDefaultHiveName;
        this.baselineDefaultHiveJoinMode = this.workingDefaultHiveJoinMode;
        this.baselineDefaultHiveMembers = this.workingDefaultHiveMembers;
        this.baselineAllowNoHive = this.workingAllowNoHive;
        this.baselineShowKofiButton = this.workingShowKofiButton;

        SettingsPage[] pages = SettingsPage.values();
        int pageGap = innerW < 340 ? 2 : 4;
        int pageEachW = (innerW - pageGap * (pages.length - 1)) / pages.length;
        int pageX = innerX;
        for (int i = 0; i < pages.length; i++) {
            SettingsPage page = pages[i];
            int btnW = (i == pages.length - 1) ? (innerX + innerW - pageX) : pageEachW;
            boolean selectedPage = (page == this.activeSettingsPage);
            Component fullLabel = page.label();
            String fitted = fitText(fullLabel.getString(), Math.max(20, btnW - 8));
            Component btnLabel = selectedPage
                ? Component.literal(fitted).withStyle(ChatFormatting.GOLD)
                : Component.literal(fitted);
            Button pageBtn = Button.builder(
                    btnLabel,
                    btn -> {
                        if (this.activeSettingsPage != page) {
                            this.activeSettingsPage = page;
                            if (this.settingsList != null) {
                                this.settingsList.setScrollAmount(0.0D);
                            }
                            this.savedSettingsScroll = 0.0D;
                            this.rebuildWidgets();
                        }
                    }
                )
                .bounds(pageX, top, btnW, CONTROL_HEIGHT)
                .tooltip(Tooltip.create(fullLabel))
                .build();
            this.settingsPageButtons.put(page, pageBtn);
            this.addRenderableWidget(pageBtn);
            pageX += btnW + pageGap;
        }

        int listTop = top + CONTROL_HEIGHT + CONTROL_GAP;
        int listHeight = Math.max(26, height - CONTROL_HEIGHT - CONTROL_GAP);
        this.settingsList = new SettingsList(this.minecraft, innerW, listHeight, listTop, 26);
        this.settingsList.setX(innerX);
        int rowW = this.settingsList.getRowWidth();

        if (this.awaitingServerSync) {
            addNoticeRow(Component.translatable("hivemind.settings.server_unsynced_notice").withStyle(ChatFormatting.GOLD), null);
        } else if (!this.canEditSharingRules) {
            addNoticeRow(Component.translatable("hivemind.settings.non_leader_notice").withStyle(ChatFormatting.YELLOW), null);
        } else if (!inWorld) {
            addNoticeRow(
                Component.translatable("hivemind.settings.local_scope_notice").withStyle(ChatFormatting.GRAY),
                Tooltip.create(Component.translatable("hivemind.settings.local_scope_notice.tooltip"))
            );
        }

        boolean canGlobal = canEditGlobalControls();
        boolean visitorValue = (inWorld && synced)
            ? ClientHiveState.isVisitorTutorialToastsEnabled()
            : (inWorld ? true : HiveMindConfig.isVisitorTutorialToastsEnabled());

        if (this.activeSettingsPage == SettingsPage.GENERAL) {
        // 1. General & Onboarding
        addCategoryHeader("hivemind.settings.section.general");
        this.visitorToastsButton = smallToggle(
            "hivemind.settings.visitor_toasts",
            "hivemind.settings.visitor_toasts.tooltip",
            visitorValue,
            canGlobal,
            (btn, val) -> applyVisitorTutorialToasts(val),
            halfColWidth(rowW)
        );
        this.showKofiToggleButton = smallToggle(
            "hivemind.settings.show_kofi_button",
            "hivemind.settings.show_kofi_button.tooltip",
            this.workingShowKofiButton,
            canGlobal,
            (btn, val) -> applyShowKofiButton(val),
            halfColWidth(rowW)
        );
        this.settingsList.addPair(this.visitorToastsButton, this.showKofiToggleButton, rowW);

        this.invitePermissionButton = CycleButton.<HiveInvitePermission>builder(
                p -> Component.translatable(p.translationKey()),
                this.workingSettings.invitePermission()
            )
            .withValues(HiveInvitePermission.values())
            .withTooltip(p -> Tooltip.create(Component.translatable("hivemind.settings.invite_permission.tooltip")))
            .create(
                0, 0, rowW, 20,
                Component.translatable("hivemind.settings.invite_permission"),
                (btn, val) -> mutateInvitePermission(val)
            );
        this.invitePermissionButton.active = this.canEditSharingRules;
        this.settingsList.addFull(this.invitePermissionButton, rowW);

        // 2. Default World Hive
        addCategoryHeader("hivemind.settings.section.world_hive");
        this.defaultHiveNameBox = new EditBox(this.font, 0, 0, rowW, 20, Component.translatable("hivemind.settings.default_hive_name"));
        this.defaultHiveNameBox.setMaxLength(HiveMindConfig.MAX_DEFAULT_HIVE_NAME_LENGTH);
        this.defaultHiveNameBox.setHint(Component.translatable("hivemind.settings.default_hive_name.hint"));
        this.defaultHiveNameBox.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.default_hive_name.tooltip")));
        this.defaultHiveNameBox.setValue(this.workingDefaultHiveName);
        this.defaultHiveNameBox.setEditable(canGlobal);
        this.defaultHiveNameBox.active = canGlobal;
        this.defaultHiveNameBox.setResponder(v -> {
            this.workingDefaultHiveName = v;
            this.defaultHiveNameDirty = true;
            this.worldHiveTextDirty = true;
        });
        this.settingsList.addFull(this.defaultHiveNameBox, rowW);

        this.defaultHiveJoinModeButton = CycleButton.<DefaultHiveJoinMode>builder(
                m -> Component.translatable(m.translationKey()),
                this.workingDefaultHiveJoinMode
            )
            .withValues(DefaultHiveJoinMode.values())
            .withTooltip(m -> Tooltip.create(Component.translatable("hivemind.settings.default_hive_join_mode.tooltip")))
            .create(
                0, 0, halfColWidth(rowW), 20,
                Component.translatable("hivemind.settings.default_hive_join_mode"),
                (btn, mode) -> {
                    this.workingDefaultHiveJoinMode = mode;
                    updateDefaultHiveMembersBoxState(canGlobal);
                    commitWorldHiveConfig();
                }
            );
        this.defaultHiveJoinModeButton.active = canGlobal;

        this.allowNoHiveButton = smallToggle(
            "hivemind.settings.allow_no_hive",
            "hivemind.settings.allow_no_hive.tooltip",
            this.workingAllowNoHive,
            canGlobal,
            (btn, val) -> {
                this.workingAllowNoHive = val;
                commitWorldHiveConfig();
            },
            halfColWidth(rowW)
        );
        this.settingsList.addPair(this.defaultHiveJoinModeButton, this.allowNoHiveButton, rowW);

        this.defaultHiveMembersBox = new EditBox(this.font, 0, 0, rowW, 20, Component.translatable("hivemind.settings.default_hive_members"));
        this.defaultHiveMembersBox.setMaxLength(1024);
        this.defaultHiveMembersBox.setHint(Component.translatable("hivemind.settings.default_hive_members.hint"));
        this.defaultHiveMembersBox.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.default_hive_members.tooltip")));
        this.defaultHiveMembersBox.setValue(this.workingDefaultHiveMembers);
        this.defaultHiveMembersBox.setResponder(v -> {
            this.workingDefaultHiveMembers = v;
            this.defaultHiveMembersDirty = true;
            this.worldHiveTextDirty = true;
        });
        updateDefaultHiveMembersBoxState(canGlobal);
        this.settingsList.addFull(this.defaultHiveMembersBox, rowW);

        this.applyWorldHiveButton = Button.builder(
                Component.translatable("hivemind.settings.world_hive.apply"),
                btn -> commitWorldHiveConfig()
            )
            .bounds(0, 0, rowW, 20)
            .tooltip(Tooltip.create(Component.translatable("hivemind.settings.world_hive.apply.tooltip")))
            .build();
        this.applyWorldHiveButton.active = canGlobal;
        this.settingsList.addFull(this.applyWorldHiveButton, rowW);
        }

        if (this.activeSettingsPage == SettingsPage.SHARING) {
        // 3. Progression & Scaling
        addCategoryHeader("hivemind.settings.section.progression");
        this.hungerSlider = new WeightSlider(
            halfColWidth(rowW), 20,
            "hivemind.settings.hunger_weight",
            HiveMindConfig.KEY_HUNGER_WEIGHT,
            this.workingSettings.hungerWeight(),
            HiveSettings::hungerWeight
        );
        this.hungerSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.hunger_weight.tooltip")));
        this.hungerSlider.active = this.canEditSharingRules;

        this.xpSlider = new WeightSlider(
            halfColWidth(rowW), 20,
            "hivemind.settings.xp_weight",
            HiveMindConfig.KEY_XP_WEIGHT,
            this.workingSettings.xpWeight(),
            HiveSettings::xpWeight
        );
        this.xpSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.xp_weight.tooltip")));
        this.xpSlider.active = this.canEditSharingRules;
        this.settingsList.addPair(this.hungerSlider, this.xpSlider, rowW);

        var syncEffectsBtn = trackedBoolToggle(HiveMindConfig.KEY_SYNC_EFFECTS, "hivemind.settings.sync_effects", "hivemind.settings.sync_effects.tooltip", this.workingSettings.syncEffects(), halfColWidth(rowW));
        var syncAdvBtn = trackedBoolToggle(HiveMindConfig.KEY_SYNC_ADVANCEMENTS, "hivemind.settings.sync_advancements", "hivemind.settings.sync_advancements.tooltip", this.workingSettings.syncAdvancements(), halfColWidth(rowW));
        this.settingsList.addPair(syncEffectsBtn, syncAdvBtn, rowW);

        // 4. Synced Inventory & Equipment
        addCategoryHeader("hivemind.settings.section.slots");
        this.configureSlotsButton = Button.builder(
                buildConfigureSlotsLabel(this.workingSettings),
                btn -> openSlotGridScreen()
            )
            .bounds(0, 0, halfColWidth(rowW), 20)
            .tooltip(Tooltip.create(Component.translatable("hivemind.settings.configure_slots.tooltip")))
            .build();
        this.configureSlotsButton.active = this.canEditSharingRules;

        var sharedStorageBtn = trackedBoolToggle(HiveMindConfig.KEY_SHARED_STORAGE, "hivemind.settings.shared_storage", "hivemind.settings.shared_storage.tooltip", this.workingSettings.sharedStorage(), halfColWidth(rowW));
        this.settingsList.addPair(this.configureSlotsButton, sharedStorageBtn, rowW);

        CycleButton<Boolean> hotbarBtn = CycleButton.onOffBuilder(this.workingSettings.syncHotbar())
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.sync_hotbar.tooltip")))
            .create(
                0, 0, halfColWidth(rowW), 20,
                Component.translatable("hivemind.settings.sync_hotbar"),
                (btn, value) -> {
                    mutateBooleanSetting(HiveMindConfig.KEY_SYNC_HOTBAR, value);
                    updateMainHandCoupling(value, this.workingSettings.syncMainHand());
                }
            );
        hotbarBtn.active = this.canEditSharingRules;
        this.booleanButtons.put(HiveMindConfig.KEY_SYNC_HOTBAR, hotbarBtn);

        this.mainHandButton = CycleButton.onOffBuilder(this.workingSettings.syncMainHand())
            .withTooltip(v -> Tooltip.create(Component.translatable(
                this.workingSettings.syncHotbar()
                    ? "hivemind.settings.sync_main_hand.tooltip"
                    : "hivemind.settings.sync_main_hand.coupled_tooltip"
            )))
            .create(
                0, 0, halfColWidth(rowW), 20,
                Component.translatable("hivemind.settings.sync_main_hand"),
                (btn, value) -> mutateBooleanSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, value)
            );
        this.booleanButtons.put(HiveMindConfig.KEY_SYNC_MAIN_HAND, this.mainHandButton);
        updateMainHandCoupling(this.workingSettings.syncHotbar(), this.workingSettings.syncMainHand());
        this.settingsList.addPair(hotbarBtn, this.mainHandButton, rowW);

        this.settingsList.addPair(
            trackedBoolToggle(HiveMindConfig.KEY_SYNC_OFF_HAND, "hivemind.settings.sync_off_hand", "hivemind.settings.sync_off_hand.tooltip", this.workingSettings.syncOffHand(), halfColWidth(rowW)),
            trackedBoolToggle(HiveMindConfig.KEY_SYNC_HELMET, "hivemind.settings.sync_helmet", "hivemind.settings.sync_helmet.tooltip", this.workingSettings.syncHelmet(), halfColWidth(rowW)),
            rowW
        );
        this.settingsList.addPair(
            trackedBoolToggle(HiveMindConfig.KEY_SYNC_CHESTPLATE, "hivemind.settings.sync_chestplate", "hivemind.settings.sync_chestplate.tooltip", this.workingSettings.syncChestplate(), halfColWidth(rowW)),
            trackedBoolToggle(HiveMindConfig.KEY_SYNC_LEGGINGS, "hivemind.settings.sync_leggings", "hivemind.settings.sync_leggings.tooltip", this.workingSettings.syncLeggings(), halfColWidth(rowW)),
            rowW
        );
        var bootsBtn = trackedBoolToggle(HiveMindConfig.KEY_SYNC_BOOTS, "hivemind.settings.sync_boots", "hivemind.settings.sync_boots.tooltip", this.workingSettings.syncBoots(), rowW);
        this.settingsList.addFull(bootsBtn, rowW);

        addNoticeRow(
            Component.translatable("hivemind.settings.slots_duplication_warning").withStyle(ChatFormatting.YELLOW),
            Tooltip.create(Component.translatable("hivemind.settings.slots_duplication_warning.tooltip"))
        );
        }

        if (this.activeSettingsPage == SettingsPage.SURVIVAL) {
        // 5. Combat & Hazards
        addCategoryHeader("hivemind.settings.section.combat");
        this.settingsList.addPair(
            trackedBoolToggle(HiveMindConfig.KEY_SHARED_KNOCKBACK, "hivemind.settings.shared_knockback", "hivemind.settings.shared_knockback.tooltip", this.workingSettings.sharedKnockback(), halfColWidth(rowW)),
            trackedBoolToggle(HiveMindConfig.KEY_FRIENDLY_PETS, "hivemind.settings.friendly_pets", "hivemind.settings.friendly_pets.tooltip", this.workingSettings.friendlyPets(), halfColWidth(rowW)),
            rowW
        );
        this.settingsList.addPair(
            scalingToggle(HiveMindConfig.KEY_LAVA_DAMAGE_MODE, "hivemind.settings.lava_damage_mode", "hivemind.settings.lava_damage_mode.tooltip", this.workingSettings.lavaDamageMode(), halfColWidth(rowW)),
            scalingToggle(HiveMindConfig.KEY_UNDERWATER_BREATH_MODE, "hivemind.settings.underwater_breath_mode", "hivemind.settings.underwater_breath_mode.tooltip", this.workingSettings.underwaterBreathMode(), halfColWidth(rowW)),
            rowW
        );
        this.settingsList.addFull(
            scalingToggle(HiveMindConfig.KEY_DOT_DAMAGE_MODE, "hivemind.settings.dot_damage_mode", "hivemind.settings.dot_damage_mode.tooltip", this.workingSettings.dotDamageMode(), rowW),
            rowW
        );

        // 6. Death Rules
        addCategoryHeader("hivemind.settings.section.death");
        CycleButton<Boolean> excludeCreativeBtn = CycleButton.onOffBuilder(this.workingSettings.excludeCreativeFromDeath())
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.exclude_creative.tooltip")))
            .create(
                0, 0, halfColWidth(rowW), 20,
                Component.translatable("hivemind.settings.exclude_creative"),
                (btn, value) -> {
                    mutateBooleanSetting(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, value);
                    if (this.wipeCreativeButton != null) {
                        this.wipeCreativeButton.active = this.canEditSharingRules && value;
                    }
                }
            );
        excludeCreativeBtn.active = this.canEditSharingRules;
        this.booleanButtons.put(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, excludeCreativeBtn);

        this.wipeCreativeButton = trackedBoolToggle(
            HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH,
            "hivemind.settings.wipe_creative",
            "hivemind.settings.wipe_creative.tooltip",
            this.workingSettings.wipeCreativeInventoryOnDeath(),
            halfColWidth(rowW)
        );
        this.wipeCreativeButton.active = this.canEditSharingRules && this.workingSettings.excludeCreativeFromDeath();
        this.settingsList.addPair(excludeCreativeBtn, this.wipeCreativeButton, rowW);

        this.settingsList.addPair(
            trackedBoolToggle(HiveMindConfig.KEY_RANDOM_DEATH_LOOT, "hivemind.settings.random_death_loot", "hivemind.settings.random_death_loot.tooltip", this.workingSettings.randomDeathLoot(), halfColWidth(rowW)),
            trackedBoolToggle(HiveMindConfig.KEY_COMUNISM, "hivemind.settings.comunism", "hivemind.settings.comunism.tooltip", this.workingSettings.comunism(), halfColWidth(rowW)),
            rowW
        );
        }

        if (this.activeSettingsPage == SettingsPage.WORLD) {
        // 7. Teleport & Audio
        addCategoryHeader("hivemind.settings.section.world_audio");
        this.settingsList.addPair(
            trackedBoolToggle(HiveMindConfig.KEY_SHARED_ENDER_PEARL, "hivemind.settings.shared_ender_pearl", "hivemind.settings.shared_ender_pearl.tooltip", this.workingSettings.sharedEnderPearl(), halfColWidth(rowW)),
            trackedBoolToggle(HiveMindConfig.KEY_SHARED_PORTALS, "hivemind.settings.shared_portals", "hivemind.settings.shared_portals.tooltip", this.workingSettings.sharedPortals(), halfColWidth(rowW)),
            rowW
        );
        CycleButton<Boolean> sharedMobSoundsBtn = CycleButton.onOffBuilder(this.workingSettings.sharedMobSounds())
            .withTooltip(v -> Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sounds.tooltip")))
            .create(
                0, 0, halfColWidth(rowW), 20,
                Component.translatable("hivemind.settings.shared_mob_sounds"),
                (btn, value) -> {
                    mutateBooleanSetting(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, value);
                    updateMobSoundControlsState(value, this.workingSettings.sharedMobSoundFilter());
                }
            );
        sharedMobSoundsBtn.active = this.canEditSharingRules;
        this.booleanButtons.put(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, sharedMobSoundsBtn);
        this.settingsList.addPair(
            trackedBoolToggle(HiveMindConfig.KEY_UNDERWATER_MUFFLE, "hivemind.settings.underwater_muffle", "hivemind.settings.underwater_muffle.tooltip", this.workingSettings.underwaterMuffle(), halfColWidth(rowW)),
            sharedMobSoundsBtn,
            rowW
        );

        this.mobSoundFilterButton = CycleButton.<HiveMindConfig.MobSoundFilter>builder(
                f -> Component.translatable(f.translationKey()),
                this.workingSettings.sharedMobSoundFilter()
            )
            .withValues(HiveMindConfig.MobSoundFilter.values())
            .withTooltip(f -> Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sound_filter.tooltip")))
            .create(
                0, 0, halfColWidth(rowW), 20,
                Component.translatable("hivemind.settings.shared_mob_sound_filter"),
                (btn, filter) -> {
                    mutateMobSoundFilter(filter);
                    updateMobSoundControlsState(this.workingSettings.sharedMobSounds(), filter);
                }
            );

        this.mobSoundVolumeSlider = new MobSoundVolumeSlider(halfColWidth(rowW), 20, this.workingSettings.sharedMobSoundVolume());
        this.mobSoundVolumeSlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.shared_mob_sound_volume.tooltip")));
        updateMobSoundControlsState(this.workingSettings.sharedMobSounds(), this.workingSettings.sharedMobSoundFilter());
        this.settingsList.addPair(this.mobSoundFilterButton, this.mobSoundVolumeSlider, rowW);

        this.settingsList.addFull(
            trackedBoolToggle(HiveMindConfig.KEY_SHARED_CAVE_SOUNDS, "hivemind.settings.shared_cave_sounds", "hivemind.settings.shared_cave_sounds.tooltip", this.workingSettings.sharedCaveSounds(), rowW),
            rowW
        );

        // 8. Affinity (Experimental)
        addCategoryHeader("hivemind.settings.section.affinity_experimental");
        addNoticeRow(
            Component.translatable("hivemind.settings.affinity.experimental_notice").withStyle(ChatFormatting.YELLOW),
            Tooltip.create(Component.translatable("hivemind.settings.affinity.experimental_notice.tooltip"))
        );

        this.affinityDamageIndicator = new CompactTextWidget(
            buildAffinityHeartIndicatorText(this.workingSettings.affinity()),
            rowW
        );
        this.affinityDamageIndicator.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.heart_indicator.tooltip")));

        this.affinitySlider = new AffinitySlider(rowW, 20, this.workingSettings.affinity());
        this.affinitySlider.setTooltip(Tooltip.create(Component.translatable("hivemind.settings.affinity.tooltip")));
        this.affinitySlider.active = this.canEditSharingRules;
        this.settingsList.addFull(this.affinitySlider, rowW);
        this.settingsList.addFull(this.affinityDamageIndicator, rowW);
        }

        this.settingsList.refreshRowPositions();
        this.addRenderableWidget(this.settingsList);
        this.settingsList.setScrollAmount(this.savedSettingsScroll);
    }

    private static int halfColWidth(int rowW) {
        return (rowW - 4) / 2;
    }

    private void addCategoryHeader(String key) {
        if (this.settingsList != null) {
            this.settingsList.addEntryItem(new SettingsCategoryEntry(Component.translatable(key).withStyle(ChatFormatting.BOLD)));
        }
    }

    private void addNoticeRow(Component text, @Nullable Tooltip tooltip) {
        if (this.settingsList == null) {
            return;
        }
        int rowW = this.settingsList.getRowWidth();
        CompactTextWidget widget = new CompactTextWidget(text, rowW);
        if (tooltip != null) {
            widget.setTooltip(tooltip);
        }
        this.settingsList.addEntryItem(new SettingsWidgetsEntry(List.of(widget), rowW));
    }

    private CycleButton<Boolean> smallToggle(
        String labelKey,
        String tooltipKey,
        boolean initialValue,
        boolean active,
        CycleButton.OnValueChange<Boolean> onChange,
        int width
    ) {
        CycleButton<Boolean> btn = CycleButton.onOffBuilder(initialValue)
            .withTooltip(v -> Tooltip.create(Component.translatable(tooltipKey)))
            .create(0, 0, width, 20, Component.translatable(labelKey), onChange);
        btn.active = active;
        return btn;
    }

    private CycleButton<Boolean> trackedBoolToggle(
        String key,
        String labelKey,
        String tooltipKey,
        boolean initialValue,
        int width
    ) {
        CycleButton<Boolean> btn = smallToggle(
            labelKey,
            tooltipKey,
            initialValue,
            this.canEditSharingRules,
            (b, value) -> mutateBooleanSetting(key, value),
            width
        );
        this.booleanButtons.put(key, btn);
        return btn;
    }

    private CycleButton<HiveMindConfig.MultiMemberScalingMode> scalingToggle(
        String key,
        String labelKey,
        String tooltipKey,
        HiveMindConfig.MultiMemberScalingMode initialMode,
        int width
    ) {
        CycleButton<HiveMindConfig.MultiMemberScalingMode> btn = CycleButton.<HiveMindConfig.MultiMemberScalingMode>builder(
                m -> Component.translatable(m.translationKey()),
                initialMode
            )
            .withValues(HiveMindConfig.MultiMemberScalingMode.values())
            .withTooltip(m -> Tooltip.create(Component.translatable(tooltipKey)))
            .create(
                0, 0, width, 20,
                Component.translatable(labelKey),
                (b, value) -> mutateScalingMode(key, value)
            );
        btn.active = this.canEditSharingRules;
        this.scalingModeButtons.put(key, btn);
        return btn;
    }

    private boolean canEditGlobalControls() {
        if (!ClientHiveState.isInWorld(this.minecraft)) {
            return !ClientHiveState.isMultiplayerSession(this.minecraft);
        }
        return ClientHiveState.isSynced() && ClientHiveState.isServerAdmin();
    }

    private boolean canResetSettings() {
        return !this.awaitingServerSync && this.canEditSharingRules;
    }

    private void updateDefaultHiveMembersBoxState(boolean canGlobal) {
        if (this.defaultHiveMembersBox == null) {
            return;
        }
        boolean enabled = canGlobal && this.workingDefaultHiveJoinMode == DefaultHiveJoinMode.SELECTED;
        this.defaultHiveMembersBox.setEditable(enabled);
        this.defaultHiveMembersBox.active = enabled;
    }

    private void updateMainHandCoupling(boolean hotbarEnabled, boolean mainHandValue) {
        if (this.mainHandButton == null) {
            return;
        }
        this.mainHandButton.active = this.canEditSharingRules && hotbarEnabled;
        this.mainHandButton.setValue(hotbarEnabled && mainHandValue);
        this.mainHandButton.setTooltip(Tooltip.create(Component.translatable(
            hotbarEnabled
                ? "hivemind.settings.sync_main_hand.tooltip"
                : "hivemind.settings.sync_main_hand.coupled_tooltip"
        )));
    }

    private void updateMobSoundControlsState(boolean mobSoundsEnabled, HiveMindConfig.MobSoundFilter filter) {
        if (this.mobSoundFilterButton != null) {
            this.mobSoundFilterButton.active = this.canEditSharingRules && mobSoundsEnabled;
        }
        if (this.mobSoundVolumeSlider != null) {
            this.mobSoundVolumeSlider.active = this.canEditSharingRules && mobSoundsEnabled && filter != HiveMindConfig.MobSoundFilter.NONE;
        }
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

    private void applyShowKofiButton(boolean enabled) {
        this.workingShowKofiButton = enabled;
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.updateWorldHiveConfig(
                HiveMindUpdateWorldHiveConfigPayload.SHOW_KOFI_BUTTON,
                this.workingDefaultHiveName,
                this.workingDefaultHiveJoinMode,
                this.workingDefaultHiveMembers,
                this.workingAllowNoHive,
                enabled
            );
            return;
        }
        if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            return;
        }
        if (!HiveMindConfig.setShowKofiButton(enabled)) {
            showSaveFailure();
        }
        this.rebuildWidgets();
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
                this.workingShowKofiButton
            );
            return;
        }
        if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            return;
        }
        if (!HiveMindConfig.applyWorldHiveConfig(
            HiveMindConfig.isVisitorTutorialToastsEnabled(),
            cleanName,
            this.workingDefaultHiveJoinMode,
            cleanMembers,
            this.workingAllowNoHive,
            this.workingShowKofiButton
        )) {
            showSaveFailure();
        } else {
            this.baselineDefaultHiveName = cleanName;
            this.baselineDefaultHiveJoinMode = this.workingDefaultHiveJoinMode;
            this.baselineDefaultHiveMembers = cleanMembers;
            this.baselineAllowNoHive = this.workingAllowNoHive;
            this.baselineShowKofiButton = this.workingShowKofiButton;
            this.defaultHiveNameDirty = false;
            this.defaultHiveMembersDirty = false;
            this.worldHiveTextDirty = false;
        }
    }

    private void resetSettingsToDefaults() {
        flushPendingSliders();
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.sendSettingsUpdate(
                HiveMindUpdateSettingsPayload.resetDefaults(ClientHiveState.getCurrentHiveId())
            );
            if (canEditGlobalControls()) {
                applyVisitorTutorialToasts(true);
            }
            return;
        }
        if (ClientHiveState.isMultiplayerSession(this.minecraft)) {
            return;
        }
        if (!HiveMindConfig.resetToDefaults()) {
            showSaveFailure();
        }
        this.rebuildWidgets();
    }

    private void openSlotGridScreen() {
        if (this.minecraft == null || !this.canEditSharingRules) {
            return;
        }
        flushPendingSliders();
        boolean isWorldScope = !ClientHiveState.isInWorld(this.minecraft)
            || HiveMindData.DEFAULT_HIVE_ID.equals(ClientHiveState.getCurrentHiveId())
            || ClientHiveState.getCurrentHiveId().isBlank();
        String hiveId = isWorldScope ? HiveMindData.DEFAULT_HIVE_ID : ClientHiveState.getCurrentHiveId();
        String scopeTitle = !ClientHiveState.isInWorld(this.minecraft)
            ? Component.translatable("hivemind.slots.local_scope").getString()
            : ClientHiveState.getCurrentHiveDisplayName();
        ClientHiveActions.openInventorySlotsScreen(
            this.minecraft,
            this,
            hiveId,
            scopeTitle,
            this.workingSettings
        );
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
        if (!HiveMindConfig.applyHiveSettings(next)) {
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

    private static Component buildConfigureSlotsLabel(HiveSettings settings) {
        return Component.translatable("hivemind.settings.configure_slots", settings.syncedInventorySlotCount());
    }

    private void updateConfigureSlotsButtonLabel(HiveSettings settings) {
        if (this.configureSlotsButton != null) {
            this.configureSlotsButton.setMessage(buildConfigureSlotsLabel(settings));
        }
    }

    private void flushPendingSliders() {
        if (this.affinitySlider != null) {
            this.affinitySlider.flushPendingOnClose();
        }
        if (this.hungerSlider != null) {
            this.hungerSlider.flushPendingOnClose();
        }
        if (this.xpSlider != null) {
            this.xpSlider.flushPendingOnClose();
        }
        if (this.mobSoundVolumeSlider != null) {
            this.mobSoundVolumeSlider.flushPendingOnClose();
        }
    }

    @Override
    public void onClose() {
        flushPendingSliders();
        super.onClose();
    }

    @Override
    public void removed() {
        flushPendingSliders();
        super.removed();
    }

    private void captureUiStateSnapshot() {
        this.lastKnownShowKofi = ClientHiveState.isShowKofiButton();
        this.lastKnownSynced = ClientHiveState.isSynced();
        this.lastKnownLockedAdmin = ClientHiveState.isLockedInAdminTeam();
        this.lastKnownCanManageCustom = this.minecraft != null && ClientHiveState.canManageCurrentCustomHive(this.minecraft);
        this.lastKnownCanInvite = ClientHiveState.canManageJoinRequests(this.minecraft);
        this.lastKnownServerAdmin = ClientHiveState.isServerAdmin();
        this.lastKnownWorldDefault = ClientHiveState.isWorldDefault();
        this.lastKnownAllowNoHive = ClientHiveState.isAllowNoHive();
        this.lastKnownPrivacyMode = ClientHiveState.getCurrentPrivacyMode();
        this.lastKnownHiveId = ClientHiveState.getCurrentHiveId();
        this.lastKnownHives = List.copyOf(ClientHiveState.getHives());
        this.lastKnownInvites = List.copyOf(ClientHiveState.getPendingInvites());
        this.lastKnownOutgoing = List.copyOf(ClientHiveState.getOutgoingJoinRequests());
        this.lastKnownMembers = List.copyOf(ClientHiveState.getCurrentMembers());
        this.lastKnownJoinRequests = List.copyOf(ClientHiveState.getPendingJoinRequests());
        this.lastKnownSettings = ClientHiveState.getCurrentHiveSettings();
    }

    @Override
    protected void onHiveStateUpdated() {
        if (this.pendingTargetHiveId != null && ClientHiveState.getCurrentHiveId().equals(this.pendingTargetHiveId)) {
            this.pendingTargetHiveId = null;
            this.pendingFromInvite = false;
            this.activeTab = Tab.MY_HIVE;
            this.rebuildWidgets();
            return;
        }
        this.pendingTargetHiveId = null;
        this.pendingFromInvite = false;

        if (!ClientHiveState.isInWorld(this.minecraft)) {
            return;
        }

        boolean nextSynced = ClientHiveState.isSynced();
        boolean nextShowKofi = ClientHiveState.isShowKofiButton();
        boolean nextLockedAdmin = ClientHiveState.isLockedInAdminTeam();
        boolean nextServerAdmin = ClientHiveState.isServerAdmin();
        String nextHiveId = ClientHiveState.getCurrentHiveId();
        boolean nextWorldDefault = ClientHiveState.isWorldDefault();
        boolean nextAllowNoHive = ClientHiveState.isAllowNoHive();

        if (!nextSynced) {
            if (this.lastKnownSynced || this.activeTab != Tab.SETTINGS || nextShowKofi != this.lastKnownShowKofi) {
                this.rebuildWidgets();
            }
            return;
        }

        if (!this.lastKnownSynced
            || nextShowKofi != this.lastKnownShowKofi
            || nextLockedAdmin != this.lastKnownLockedAdmin
            || nextServerAdmin != this.lastKnownServerAdmin
            || !Objects.equals(nextHiveId, this.lastKnownHiveId)
            || nextWorldDefault != this.lastKnownWorldDefault) {
            this.rebuildWidgets();
            return;
        }

        if (this.activeTab == Tab.HIVES) {
            var nextHives = ClientHiveState.getHives();
            var nextInvites = ClientHiveState.getPendingInvites();
            var nextOutgoing = ClientHiveState.getOutgoingJoinRequests();
            if (Objects.equals(nextHives, this.lastKnownHives)
                && Objects.equals(nextInvites, this.lastKnownInvites)
                && Objects.equals(nextOutgoing, this.lastKnownOutgoing)) {
                return;
            }
            if (this.browserList != null && Objects.equals(nextOutgoing, this.lastKnownOutgoing)
                && Objects.equals(nextInvites, this.lastKnownInvites)
                && selectedActionStateUnchanged(nextHives)) {
                this.browserList.replaceEntryItems(buildBrowserEntries());
                if (this.inspectorMemberList != null) {
                    var summary = findSelectedSummary();
                    List<InspectorEntry> inspEntries = new ArrayList<>();
                    if (summary != null) {
                        if (summary.members().isEmpty()) {
                            inspEntries.add(new InspectorInfoEntry(Component.translatable("hivemind.gui.inspector.no_members")));
                        } else {
                            for (var m : summary.members()) {
                                inspEntries.add(new InspectorMemberEntry(m));
                            }
                        }
                    }
                    this.inspectorMemberList.replaceEntryItems(inspEntries);
                }
                captureUiStateSnapshot();
                return;
            }
            this.rebuildWidgets();
            return;
        }

        if (this.activeTab == Tab.MY_HIVE) {
            boolean nextCanManage = this.minecraft != null && ClientHiveState.canManageCurrentCustomHive(this.minecraft);
            boolean nextCanInvite = ClientHiveState.canManageJoinRequests(this.minecraft);
            if (nextCanManage != this.lastKnownCanManageCustom
                || nextCanInvite != this.lastKnownCanInvite
                || nextAllowNoHive != this.lastKnownAllowNoHive) {
                this.rebuildWidgets();
                return;
            }
            var nextMembers = ClientHiveState.getCurrentMembers();
            var nextReqs = ClientHiveState.getPendingJoinRequests();
            if (Objects.equals(nextMembers, this.lastKnownMembers)
                && Objects.equals(nextReqs, this.lastKnownJoinRequests)
                && Objects.equals(ClientHiveState.getCurrentPrivacyMode(), this.lastKnownPrivacyMode)
                && Objects.equals(ClientHiveState.getCurrentHiveSettings(), this.lastKnownSettings)) {
                return;
            }
            if (this.myHiveList != null) {
                this.myHiveList.replaceEntryItems(buildMyHiveEntries());
                captureUiStateSnapshot();
                return;
            }
            this.rebuildWidgets();
            return;
        }

        boolean nextCanEdit = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
        boolean nextCanGlobal = canEditGlobalControls();
        if (this.awaitingServerSync
            || nextCanEdit != this.lastKnownCanEdit
            || nextCanGlobal != this.lastKnownCanEditWorldHive) {
            this.rebuildWidgets();
            return;
        }

        captureUiStateSnapshot();
        syncSettingsWidgetsInPlace();
    }

    private boolean selectedActionStateUnchanged(List<HiveMindStateSyncPayload.HiveSummary> nextHives) {
        if (this.selectedHiveId == null) {
            return true;
        }
        HiveMindStateSyncPayload.HiveSummary prev = null;
        for (var h : this.lastKnownHives) {
            if (this.selectedHiveId.equals(h.hiveId())) {
                prev = h;
                break;
            }
        }
        HiveMindStateSyncPayload.HiveSummary next = null;
        for (var h : nextHives) {
            if (this.selectedHiveId.equals(h.hiveId())) {
                next = h;
                break;
            }
        }
        if (prev == null || next == null) {
            return prev == next;
        }
        return prev.privacyMode() == next.privacyMode()
            && prev.isCurrent() == next.isCurrent()
            && prev.managed() == next.managed();
    }

    private void syncSettingsWidgetsInPlace() {
        HiveSettings clean = ClientHiveState.getCurrentHiveSettings().sanitized();
        this.workingSettings = clean;
        mergeWorldHiveBaselineFromServer();

        booleanButtons.forEach((key, btn) -> {
            if (HiveMindConfig.KEY_SYNC_HOTBAR.equals(key)) {
                btn.setValue(clean.syncHotbar());
            } else if (!HiveMindConfig.KEY_SYNC_MAIN_HAND.equals(key)) {
                btn.setValue(readBoolSetting(clean, key));
            }
        });
        updateMainHandCoupling(clean.syncHotbar(), clean.syncMainHand());
        if (this.wipeCreativeButton != null) {
            this.wipeCreativeButton.active = this.canEditSharingRules && clean.excludeCreativeFromDeath();
        }
        if (this.visitorToastsButton != null) {
            this.visitorToastsButton.setValue(ClientHiveState.isVisitorTutorialToastsEnabled());
        }
        if (this.showKofiToggleButton != null) {
            this.showKofiToggleButton.setValue(this.workingShowKofiButton);
        }
        if (this.invitePermissionButton != null) {
            this.invitePermissionButton.setValue(clean.invitePermission());
        }
        this.scalingModeButtons.forEach((key, btn) -> btn.setValue(readScalingSetting(clean, key)));
        if (this.mobSoundFilterButton != null) {
            this.mobSoundFilterButton.setValue(clean.sharedMobSoundFilter());
        }
        updateMobSoundControlsState(clean.sharedMobSounds(), clean.sharedMobSoundFilter());
        updateConfigureSlotsButtonLabel(clean);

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
        updateDefaultHiveMembersBoxState(canEditGlobalControls());
    }

    private void mergeWorldHiveBaselineFromServer() {
        String serverName = ClientHiveState.getDefaultHiveName();
        DefaultHiveJoinMode serverJoinMode = ClientHiveState.getDefaultHiveJoinMode();
        String serverMembers = ClientHiveState.getDefaultHiveMembers();
        boolean serverAllowNoHive = ClientHiveState.isAllowNoHive();
        boolean serverShowKofi = ClientHiveState.isShowKofiButton();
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
        if (this.workingShowKofiButton == this.baselineShowKofiButton) {
            this.workingShowKofiButton = serverShowKofi;
        }
        this.baselineDefaultHiveName = serverName;
        this.baselineDefaultHiveJoinMode = serverJoinMode;
        this.baselineDefaultHiveMembers = serverMembers;
        this.baselineAllowNoHive = serverAllowNoHive;
        this.baselineShowKofiButton = serverShowKofi;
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
        if (this.workingShowKofiButton != this.baselineShowKofiButton) {
            fields |= HiveMindUpdateWorldHiveConfigPayload.SHOW_KOFI_BUTTON;
        }
        return fields;
    }

    private static boolean readBoolSetting(HiveSettings s, String key) {
        return switch (key) {
            case HiveMindConfig.KEY_SHARED_KNOCKBACK -> s.sharedKnockback();
            case HiveMindConfig.KEY_SHARED_ENDER_PEARL -> s.sharedEnderPearl();
            case HiveMindConfig.KEY_SHARED_PORTALS -> s.sharedPortals();
            case HiveMindConfig.KEY_UNDERWATER_MUFFLE -> s.underwaterMuffle();
            case HiveMindConfig.KEY_SHARED_MOB_SOUNDS -> s.sharedMobSounds();
            case HiveMindConfig.KEY_SHARED_CAVE_SOUNDS -> s.sharedCaveSounds();
            case HiveMindConfig.KEY_COMUNISM -> s.comunism();
            case HiveMindConfig.KEY_FRIENDLY_PETS -> s.friendlyPets();
            case HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH -> s.excludeCreativeFromDeath();
            case HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH -> s.wipeCreativeInventoryOnDeath();
            case HiveMindConfig.KEY_RANDOM_DEATH_LOOT -> s.randomDeathLoot();
            case HiveMindConfig.KEY_SYNC_EFFECTS -> s.syncEffects();
            case HiveMindConfig.KEY_SYNC_ADVANCEMENTS -> s.syncAdvancements();
            case HiveMindConfig.KEY_SYNC_HOTBAR -> s.syncHotbar();
            case HiveMindConfig.KEY_SYNC_HELMET -> s.syncHelmet();
            case HiveMindConfig.KEY_SYNC_CHESTPLATE -> s.syncChestplate();
            case HiveMindConfig.KEY_SYNC_LEGGINGS -> s.syncLeggings();
            case HiveMindConfig.KEY_SYNC_BOOTS -> s.syncBoots();
            case HiveMindConfig.KEY_SYNC_MAIN_HAND -> s.syncMainHand();
            case HiveMindConfig.KEY_SYNC_OFF_HAND -> s.syncOffHand();
            case HiveMindConfig.KEY_SHARED_STORAGE -> s.sharedStorage();
            default -> false;
        };
    }

    private static HiveMindConfig.MultiMemberScalingMode readScalingSetting(HiveSettings s, String key) {
        return switch (key) {
            case HiveMindConfig.KEY_LAVA_DAMAGE_MODE -> s.lavaDamageMode();
            case HiveMindConfig.KEY_UNDERWATER_BREATH_MODE -> s.underwaterBreathMode();
            case HiveMindConfig.KEY_DOT_DAMAGE_MODE -> s.dotDamageMode();
            default -> HiveMindConfig.MultiMemberScalingMode.CAP_1X;
        };
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        Button activeTabBtn = switch (this.activeTab) {
            case HIVES -> this.tabHivesButton;
            case MY_HIVE -> this.tabMyHiveButton;
            case SETTINGS -> this.tabSettingsButton;
        };
        if (activeTabBtn != null) {
            int tx = activeTabBtn.getX();
            int ty = activeTabBtn.getY();
            int tw = activeTabBtn.getWidth();
            int th = activeTabBtn.getHeight();
            g.fill(tx, ty + th - 2, tx + tw, ty + th, COLOR_TAB_ACCENT);
        }
        if (this.activeTab == Tab.SETTINGS) {
            Button activePageBtn = this.settingsPageButtons.get(this.activeSettingsPage);
            if (activePageBtn != null) {
                int px = activePageBtn.getX();
                int py = activePageBtn.getY();
                int pw = activePageBtn.getWidth();
                int ph = activePageBtn.getHeight();
                g.fill(px, py, px + pw, py + 1, COLOR_TEXT_GOLD);
                g.fill(px, py + ph - 2, px + pw, py + ph, COLOR_TEXT_GOLD);
                g.fill(px, py, px + 1, py + ph, COLOR_TEXT_GOLD);
                g.fill(px + pw - 1, py, px + pw, py + ph, COLOR_TEXT_GOLD);
            }
        }

        if (this.activeTab == Tab.HIVES && this.inspActive) {
            renderInspectorHeader(g);
        } else if (this.activeTab == Tab.MY_HIVE && !ClientHiveState.isInHive()) {
            int boxW = Math.min(240, this.panelWidth - 24);
            int boxX = this.panelLeft + (this.panelWidth - boxW) / 2;
            int boxY = this.contentTop;
            g.centeredText(
                this.font,
                Component.translatable("hivemind.gui.solo_notice"),
                boxX + boxW / 2,
                boxY + 10,
                COLOR_TEXT_MUTED
            );
        } else if (this.activeTab == Tab.MY_HIVE && ClientHiveState.isInHive()
            && ClientHiveState.getCurrentMembers().isEmpty()
            && ClientHiveState.getPendingJoinRequests().isEmpty()) {
            g.centeredText(
                this.font,
                Component.translatable("hivemind.gui.inspector.no_members"),
                this.panelLeft + this.panelWidth / 2,
                this.contentTop + 32,
                COLOR_TEXT_MUTED
            );
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        if (this.activeTab == Tab.HIVES && this.inspActive) {
            var summary = findSelectedSummary();
            int border = (summary != null && summary.isCurrent()) ? COLOR_ROW_ACTIVE_BORDER
                : (findSelectedInvite() != null ? COLOR_ROW_INVITE_BORDER : COLOR_PANEL_BORDER);
            drawBox(g, this.inspRectX, this.inspRectY, this.inspRectW, this.inspRectH, COLOR_INSPECTOR_BG, border);
        }
    }

    private void renderInspectorHeader(GuiGraphicsExtractor g) {
        var summary = findSelectedSummary();
        var invite = findSelectedInvite();
        if (summary == null && invite == null) {
            g.centeredText(
                this.font,
                Component.translatable("hivemind.gui.inspector.empty"),
                this.inspRectX + this.inspRectW / 2,
                this.inspRectY + this.inspRectH / 2 - 4,
                COLOR_TEXT_MUTED
            );
            return;
        }
        int x = this.inspRectX + 6;
        int y = this.inspRectY + 5;
        int maxW = this.inspRectW - 12;
        boolean compact = this.inspRectH < 115;

        String titleText = summary != null ? summary.displayName() : invite.displayName();
        int titleColor = (summary != null && summary.isCurrent()) ? COLOR_TEXT_GOLD
            : (invite != null ? COLOR_ROW_INVITE_BORDER : COLOR_TEXT_PRIMARY);
        String trimmedTitle = trimToWidth(titleText, maxW);
        g.text(this.font, Component.literal(trimmedTitle), x, y, titleColor);

        if (summary != null) {
            boolean isGlobal = HiveMindData.DEFAULT_HIVE_ID.equals(summary.hiveId());
            Component line2;
            if (isGlobal) {
                line2 = Component.translatable("hivemind.gui.inspector.global_subtitle", summary.onlineCount(), summary.totalCount());
            } else {
                line2 = Component.translatable(
                    "hivemind.gui.inspector.summary_line",
                    summary.onlineCount(),
                    summary.totalCount(),
                    Component.translatable(summary.privacyMode().translationKey())
                );
            }
            g.text(this.font, trimToWidth(line2.getString(), maxW), x, y + 11, COLOR_TEXT_MUTED);

            if (!compact && !isGlobal) {
                String leader = summary.leaderName().isBlank()
                    ? Component.translatable("hivemind.gui.leader_none").getString()
                    : summary.leaderName();
                Component line3 = Component.translatable("hivemind.gui.leader_label", leader);
                g.text(this.font, trimToWidth(line3.getString(), maxW), x, y + 21, COLOR_TEXT_MUTED);
            }
        } else if (invite != null) {
            Component line2 = Component.translatable("hivemind.gui.invite.banner", invite.displayName());
            g.text(this.font, trimToWidth(line2.getString(), maxW), x, y + 11, COLOR_ROW_INVITE_BORDER);
        }
    }

    private String trimToWidth(String text, int maxW) {
        return fitText(text, maxW);
    }

    // -------------------------------------------------------------------------
    // Shared Styled SelectionList Base (no vanilla dirt/separator textures)
    // -------------------------------------------------------------------------

    private abstract static class StyledSelectionList<E extends ContainerObjectSelectionList.Entry<E>> extends ContainerObjectSelectionList<E> {
        protected StyledSelectionList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        void addEntryItem(E entry) {
            this.addEntry(entry);
        }

        void replaceEntryItems(List<E> entries) {
            double prevScroll = this.scrollAmount();
            this.replaceEntries(entries);
            this.setScrollAmount(prevScroll);
        }

        void refreshRowPositions() {
            replaceEntryItems(List.copyOf(this.children()));
        }

        @Override
        public int getRowLeft() {
            if (this.scrollable()) {
                int innerLeft = this.getX() + 1;
                int innerRight = this.scrollBarX();
                int usableWidth = Math.max(1, innerRight - innerLeft);
                return innerLeft + Math.max(0, (usableWidth - this.getRowWidth()) / 2);
            }
            return super.getRowLeft();
        }

        @Override
        public int getRowWidth() {
            // Keep widgets clear of the scrollbar and list padding, even with long translations.
            return Math.max(1, this.width - 24);
        }

        @Override
        protected int scrollBarX() {
            return this.getX() + this.width - 7;
        }

        @Override
        protected void extractListBackground(GuiGraphicsExtractor graphics) {
            drawBox(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), 0x6010141C, COLOR_PANEL_BORDER);
        }

        @Override
        protected void extractListSeparators(GuiGraphicsExtractor graphics) {
            // Omitted intentionally so dark panel styling stays cohesive.
        }
    }

    // -------------------------------------------------------------------------
    // Left Browser List Entries (Hives Tab)
    // -------------------------------------------------------------------------

    private final class BrowserList extends StyledSelectionList<HiveBrowserRow> {
        private BrowserList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (super.mouseClicked(event, doubleClick)) {
                return true;
            }
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                HiveBrowserRow row = this.getEntryAtPosition(event.x(), event.y());
                if (row == null && event.x() >= this.getX() && event.x() < this.scrollBarX()
                    && event.y() >= this.getY() && event.y() < this.getY() + this.getHeight()) {
                    for (HiveBrowserRow candidate : this.children()) {
                        if (event.y() >= candidate.getY() && event.y() < candidate.getY() + candidate.getHeight()) {
                            row = candidate;
                            break;
                        }
                    }
                }
                if (row != null) {
                    selectHiveForInspection(row.hiveId, true);
                    return true;
                }
            }
            return false;
        }
    }

    private final class HiveBrowserRow extends ContainerObjectSelectionList.Entry<HiveBrowserRow> {
        private final String hiveId;
        private final String displayName;
        private final HivePrivacyMode privacyMode;
        private final String leaderName;
        private final int onlineCount;
        private final int totalCount;
        private final boolean isCurrent;
        private final boolean isInvite;
        private final boolean managed;
        private final boolean selected;
        private final AbstractButton cardButton;

        private HiveBrowserRow(
            String hiveId,
            String displayName,
            HivePrivacyMode privacyMode,
            String leaderName,
            int onlineCount,
            int totalCount,
            boolean isCurrent,
            boolean isInvite,
            boolean managed,
            boolean selected
        ) {
            this.hiveId = hiveId;
            this.displayName = displayName;
            this.privacyMode = privacyMode;
            this.leaderName = leaderName;
            this.onlineCount = onlineCount;
            this.totalCount = totalCount;
            this.isCurrent = isCurrent;
            this.isInvite = isInvite;
            this.managed = managed;
            this.selected = selected;
            this.cardButton = new AbstractButton(0, 0, 100, Math.max(1, TWO_LINE_CARD_ROW_HEIGHT - CARD_ROW_GAP), Component.literal(displayName)) {
                @Override
                public void onPress(InputWithModifiers input) {
                    selectHiveForInspection(HiveBrowserRow.this.hiveId, true);
                }

                @Override
                protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
                    int x = this.getX();
                    int y = this.getY();
                    int w = this.getWidth();
                    int h = this.getHeight();
                    int bg = HiveBrowserRow.this.selected ? 0xE8243246 : (this.isHoveredOrFocused() ? COLOR_ROW_HOVER : COLOR_ROW_BG);
                    int border = HiveBrowserRow.this.selected
                        ? COLOR_TAB_ACCENT
                        : (HiveBrowserRow.this.isCurrent
                            ? COLOR_ROW_ACTIVE_BORDER
                            : (HiveBrowserRow.this.isInvite ? COLOR_ROW_INVITE_BORDER : COLOR_ROW_BORDER));
                    drawBox(g, x, y, w, h, bg, border);

                    int maxTextW = Math.max(20, w - 22);
                    String titleStr = HiveBrowserRow.this.isInvite
                        ? Component.translatable("hivemind.gui.invite.banner", HiveBrowserRow.this.displayName).getString()
                        : HiveBrowserRow.this.displayName;
                    int titleColor = HiveBrowserRow.this.isInvite
                        ? COLOR_ROW_INVITE_BORDER
                        : (HiveBrowserRow.this.isCurrent ? COLOR_TEXT_GOLD : COLOR_TEXT_PRIMARY);
                    g.text(HiveMindHubScreen.this.font, trimToWidth(titleStr, maxTextW), x + 5, y + 5, titleColor);

                    String subStr;
                    if (HiveBrowserRow.this.isInvite) {
                        subStr = HiveBrowserRow.this.leaderName.isBlank()
                            ? Component.translatable("hivemind.gui.leader_none").getString()
                            : Component.translatable("hivemind.gui.leader_label", HiveBrowserRow.this.leaderName).getString();
                    } else {
                        Component privacyTag = !HiveBrowserRow.this.managed
                            ? Component.translatable("hivemind.gui.world_default_tag")
                            : Component.translatable(HiveBrowserRow.this.privacyMode.translationKey());
                        subStr = Component.translatable("hivemind.gui.members_count", HiveBrowserRow.this.onlineCount, HiveBrowserRow.this.totalCount).getString()
                            + " · " + privacyTag.getString();
                        if (HiveBrowserRow.this.isCurrent) {
                            subStr = "[" + Component.translatable("hivemind.gui.active_badge").getString() + "] " + subStr;
                        }
                    }
                    g.text(HiveMindHubScreen.this.font, trimToWidth(subStr, maxTextW), x + 5, y + 17, COLOR_TEXT_MUTED);
                    g.text(
                        HiveMindHubScreen.this.font,
                        HiveBrowserRow.this.selected ? "•" : ">",
                        x + w - 11,
                        y + (h - 8) / 2,
                        HiveBrowserRow.this.selected ? COLOR_TAB_ACCENT : COLOR_TEXT_MUTED
                    );
                }

                @Override
                protected void updateWidgetNarration(NarrationElementOutput output) {
                    output.add(NarratedElementType.TITLE, Component.literal(HiveBrowserRow.this.displayName));
                }
            };
        }

        private void syncCardBounds() {
            this.cardButton.setPosition(this.getContentX(), this.getContentY());
            this.cardButton.setSize(this.getContentWidth(), Math.max(1, this.getContentHeight() - CARD_ROW_GAP));
        }

        @Override
        public void setX(int x) {
            super.setX(x);
            syncCardBounds();
        }

        @Override
        public void setY(int y) {
            super.setY(y);
            syncCardBounds();
        }

        @Override
        public void setWidth(int width) {
            super.setWidth(width);
            syncCardBounds();
        }

        @Override
        public void setHeight(int height) {
            super.setHeight(height);
            syncCardBounds();
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                if (this.cardButton.isMouseOver(event.x(), event.y())) {
                    return this.cardButton.mouseClicked(event, doubleClick);
                }
                if (this.isMouseOver(event.x(), event.y())) {
                    if (HiveMindHubScreen.this.minecraft != null) {
                        this.cardButton.playDownSound(HiveMindHubScreen.this.minecraft.getSoundManager());
                    }
                    selectHiveForInspection(this.hiveId, true);
                    return true;
                }
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            syncCardBounds();
            this.cardButton.extractRenderState(g, mouseX, mouseY, partialTick);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.cardButton);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.cardButton);
        }
    }

    // -------------------------------------------------------------------------
    // Right Inspector Member List (Hives Tab)
    // -------------------------------------------------------------------------

    private final class InspectorMemberList extends StyledSelectionList<InspectorEntry> {
        private InspectorMemberList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        protected void extractListBackground(GuiGraphicsExtractor graphics) {
            // Draws directly inside parent Inspector Box without extra nested border.
        }
    }

    private abstract static class InspectorEntry extends ContainerObjectSelectionList.Entry<InspectorEntry> {
        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    private final class InspectorInfoEntry extends InspectorEntry {
        private final Component message;

        private InspectorInfoEntry(Component message) {
            this.message = message;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            g.text(
                HiveMindHubScreen.this.font,
                trimToWidth(this.message.getString(), Math.max(20, this.getContentWidth() - 6)),
                this.getContentX() + 3,
                this.getContentY() + 3,
                COLOR_TEXT_MUTED
            );
        }
    }

    private final class InspectorMemberEntry extends InspectorEntry {
        private final HiveMindStateSyncPayload.MemberSummary member;

        private InspectorMemberEntry(HiveMindStateSyncPayload.MemberSummary member) {
            this.member = member;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int x = this.getContentX();
            int y = this.getContentY();
            int maxW = Math.max(20, this.getContentWidth() - 14);
            int dotColor = this.member.online() ? COLOR_ONLINE_DOT : COLOR_OFFLINE_DOT;
            g.fill(x + 3, y + 5, x + 7, y + 9, dotColor);

            String label = this.member.name();
            if (this.member.leader()) {
                label = label + " [" + Component.translatable("hivemind.gui.leader_badge").getString() + "]";
            } else if (!this.member.online()) {
                label = label + " (" + Component.translatable("hivemind.gui.offline_badge").getString() + ")";
            }
            int nameColor = this.member.leader()
                ? COLOR_TEXT_GOLD
                : (this.member.online() ? COLOR_TEXT_PRIMARY : COLOR_TEXT_MUTED);
            g.text(HiveMindHubScreen.this.font, trimToWidth(label, maxW), x + 11, y + 3, nameColor);
        }
    }

    // -------------------------------------------------------------------------
    // My Hive List (Members & Join Requests)
    // -------------------------------------------------------------------------

    private final class MyHiveList extends StyledSelectionList<MyHiveEntry> {
        private MyHiveList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }
    }

    private abstract static class MyHiveEntry extends ContainerObjectSelectionList.Entry<MyHiveEntry> {
    }

    private final class MyHiveSummaryRow extends MyHiveEntry {
        private final Component title;
        private final Component details;
        private final int accentColor;

        private MyHiveSummaryRow(Component title, Component details, int accentColor) {
            this.title = title;
            this.details = details;
            this.accentColor = accentColor;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight() - CARD_ROW_GAP;
            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, COLOR_ROW_BORDER);
            g.fill(x + 1, y + 1, x + 4, y + h - 1, this.accentColor);
            g.text(HiveMindHubScreen.this.font, trimToWidth(this.title.getString(), Math.max(20, w - 14)), x + 8, y + 6, this.accentColor);
            g.text(HiveMindHubScreen.this.font, trimToWidth(this.details.getString(), Math.max(20, w - 14)), x + 8, y + 20, COLOR_TEXT_MUTED);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    private final class MyHiveRequestRow extends MyHiveEntry {
        private final HiveMindStateSyncPayload.JoinRequestSummary request;
        private final Button acceptButton;
        private final Button denyButton;

        private MyHiveRequestRow(HiveMindStateSyncPayload.JoinRequestSummary request) {
            this.request = request;
            this.acceptButton = Button.builder(
                    Component.translatable("hivemind.gui.invite.accept"),
                    btn -> ClientHiveActions.approveJoinRequest(request.requesterUuid())
                )
                .bounds(0, 0, 54, 18)
                .build();
            this.denyButton = Button.builder(
                    Component.translatable("hivemind.gui.invite.decline"),
                    btn -> ClientHiveActions.denyJoinRequest(request.requesterUuid())
                )
                .bounds(0, 0, 54, 18)
                .build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight() - CARD_ROW_GAP;
            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, COLOR_ROW_INVITE_BORDER);

            int btnY = y + (h - 18) / 2;
            this.denyButton.setPosition(x + w - 58, btnY);
            this.acceptButton.setPosition(x + w - 116, btnY);
            int maxW = Math.max(20, w - 126);
            Component label = Component.translatable("hivemind.gui.join_request.row", this.request.requesterName());
            g.text(HiveMindHubScreen.this.font, trimToWidth(label.getString(), maxW), x + 6, y + (h - 8) / 2, COLOR_TEXT_ACCENT);

            this.acceptButton.extractRenderState(g, mouseX, mouseY, partialTick);
            this.denyButton.extractRenderState(g, mouseX, mouseY, partialTick);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.acceptButton, this.denyButton);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.acceptButton, this.denyButton);
        }
    }

    private final class MyHiveMemberRow extends MyHiveEntry {
        private final HiveMindStateSyncPayload.MemberSummary member;
        private final @Nullable Button promoteButton;
        private final @Nullable Button kickButton;

        private MyHiveMemberRow(
            HiveMindStateSyncPayload.MemberSummary member,
            boolean isSelf,
            boolean canManageMembers
        ) {
            this.member = member;
            if (canManageMembers && !isSelf) {
                if (!member.leader()) {
                    this.promoteButton = Button.builder(
                            Component.translatable("hivemind.gui.promote_short"),
                            btn -> ClientHiveActions.confirmPromote(
                                HiveMindHubScreen.this.minecraft,
                                HiveMindHubScreen.this,
                                member.uuid(),
                                member.name(),
                                ClientHiveState.getCurrentHiveDisplayName()
                            )
                        )
                        .bounds(0, 0, 52, 18)
                        .build();
                } else {
                    this.promoteButton = null;
                }
                this.kickButton = Button.builder(
                        Component.translatable("hivemind.gui.kick_short"),
                        btn -> ClientHiveActions.confirmKick(
                            HiveMindHubScreen.this.minecraft,
                            HiveMindHubScreen.this,
                            member.uuid(),
                            member.name(),
                            ClientHiveState.getCurrentHiveDisplayName()
                        )
                    )
                    .bounds(0, 0, 44, 18)
                    .build();
            } else {
                this.promoteButton = null;
                this.kickButton = null;
            }
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight() - CARD_ROW_GAP;
            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, COLOR_ROW_BORDER);

            int dotColor = this.member.online() ? COLOR_ONLINE_DOT : COLOR_OFFLINE_DOT;
            g.fill(x + 6, y + h / 2 - 2, x + 10, y + h / 2 + 2, dotColor);

            int rightOccupied = 6;
            int btnY = y + (h - 18) / 2;
            if (this.kickButton != null) {
                this.kickButton.setPosition(x + w - 48, btnY);
                this.kickButton.extractRenderState(g, mouseX, mouseY, partialTick);
                rightOccupied += 50;
            }
            if (this.promoteButton != null) {
                this.promoteButton.setPosition(x + w - rightOccupied - 54, btnY);
                this.promoteButton.extractRenderState(g, mouseX, mouseY, partialTick);
                rightOccupied += 58;
            }

            String label = this.member.name();
            if (this.member.leader()) {
                label = label + " [" + Component.translatable("hivemind.gui.leader_badge").getString() + "]";
            } else if (!this.member.online()) {
                label = label + " (" + Component.translatable("hivemind.gui.offline_badge").getString() + ")";
            }
            int nameColor = this.member.leader()
                ? COLOR_TEXT_GOLD
                : (this.member.online() ? COLOR_TEXT_PRIMARY : COLOR_TEXT_MUTED);
            int maxTextW = Math.max(20, w - 16 - rightOccupied);
            g.text(HiveMindHubScreen.this.font, trimToWidth(label, maxTextW), x + 15, y + (h - 8) / 2, nameColor);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            List<GuiEventListener> list = new ArrayList<>(2);
            if (this.promoteButton != null) {
                list.add(this.promoteButton);
            }
            if (this.kickButton != null) {
                list.add(this.kickButton);
            }
            return list;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            List<NarratableEntry> list = new ArrayList<>(2);
            if (this.promoteButton != null) {
                list.add(this.promoteButton);
            }
            if (this.kickButton != null) {
                list.add(this.kickButton);
            }
            return list;
        }
    }

    // -------------------------------------------------------------------------
    // Settings Scroll List & Entries
    // -------------------------------------------------------------------------

    /**
     * A bounded two-line text row. Vanilla MultiLineTextWidget grows taller than the fixed-height
     * selection-list row and was the source of translated notices painting over the next control.
     */
    private final class CompactTextWidget extends AbstractWidget {
        private CompactTextWidget(Component message, int width) {
            super(0, 0, width, 20, message);
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            List<FormattedCharSequence> lines = HiveMindHubScreen.this.font.split(this.getMessage(), Math.max(20, this.width));
            int visibleLines = Math.min(2, lines.size());
            int y = this.getY() + (visibleLines <= 1 ? 6 : 1);
            for (int i = 0; i < visibleLines; i++) {
                g.text(HiveMindHubScreen.this.font, lines.get(i), this.getX(), y, COLOR_TEXT_MUTED);
                y += HiveMindHubScreen.this.font.lineHeight + 1;
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, this.getMessage());
        }
    }

    private final class SettingsList extends StyledSelectionList<SettingsEntry> {
        private SettingsList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        void addFull(AbstractWidget widget, int rowW) {
            widget.setWidth(rowW);
            this.addEntryItem(new SettingsWidgetsEntry(List.of(widget), rowW));
        }

        void addPair(AbstractWidget left, AbstractWidget right, int rowW) {
            if (rowW < 340) {
                addFull(left, rowW);
                addFull(right, rowW);
                return;
            }
            int colW = halfColWidth(rowW);
            left.setWidth(colW);
            right.setWidth(colW);
            this.addEntryItem(new SettingsWidgetsEntry(List.of(left, right), rowW));
        }
    }

    private abstract static class SettingsEntry extends ContainerObjectSelectionList.Entry<SettingsEntry> {
    }

    private final class SettingsCategoryEntry extends SettingsEntry {
        private final Component label;

        private SettingsCategoryEntry(Component label) {
            this.label = label;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            g.fill(x, y + 18, x + w, y + 19, COLOR_PANEL_BORDER);
            g.text(
                HiveMindHubScreen.this.font,
                fitText(this.label.getString(), Math.max(20, w - 4)),
                x + 2,
                y + 7,
                COLOR_TEXT_GOLD
            );
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(new NarratableEntry() {
                @Override
                public NarrationPriority narrationPriority() {
                    return NarrationPriority.HOVERED;
                }

                @Override
                public void updateNarration(NarrationElementOutput output) {
                    output.add(NarratedElementType.TITLE, SettingsCategoryEntry.this.label);
                }
            });
        }
    }

    private static final class SettingsWidgetsEntry extends SettingsEntry {
        private final List<AbstractWidget> widgets;

        private SettingsWidgetsEntry(List<AbstractWidget> widgets, int rowW) {
            this.widgets = widgets;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            int x = this.getContentX();
            int y = this.getContentY() + 1;
            int contentWidth = Math.max(1, this.getContentWidth());
            if (this.widgets.size() == 1) {
                AbstractWidget w = this.widgets.get(0);
                w.setWidth(contentWidth);
                w.setPosition(x, y);
                w.extractRenderState(g, mouseX, mouseY, partialTick);
            } else if (this.widgets.size() == 2) {
                int colW = halfColWidth(contentWidth);
                AbstractWidget left = this.widgets.get(0);
                AbstractWidget right = this.widgets.get(1);
                left.setWidth(colW);
                right.setWidth(contentWidth - colW - 4);
                left.setPosition(x, y);
                right.setPosition(x + colW + 4, y);
                left.extractRenderState(g, mouseX, mouseY, partialTick);
                right.extractRenderState(g, mouseX, mouseY, partialTick);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return this.widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return this.widgets;
        }
    }

    // -------------------------------------------------------------------------
    // Settings Sliders (Deferred Commit)
    // -------------------------------------------------------------------------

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

        private void updateIndicator(int percent) {
            if (HiveMindHubScreen.this.affinityDamageIndicator != null) {
                HiveMindHubScreen.this.affinityDamageIndicator.setMessage(buildAffinityHeartIndicatorText(percent));
            }
        }

        @Override
        protected void updateMessage() {
            boolean full = this.displayPercent >= HiveMindConfig.MAX_AFFINITY;
            Component deathBadge = Component.translatable(
                full ? "hivemind.settings.affinity.linked_tag" : "hivemind.settings.affinity.unlinked_tag"
            ).withStyle(full ? ChatFormatting.RED : ChatFormatting.GREEN);
            this.setMessage(Component.translatable("hivemind.settings.affinity.ui", this.displayPercent, deathBadge));
            updateIndicator(this.displayPercent);
        }

        @Override
        protected void onPreviewChanged() {
            this.displayPercent = snappedPercent();
            updateIndicator(this.displayPercent);
        }

        @Override
        protected void commitValue() {
            if (this.displayPercent != HiveMindHubScreen.this.workingSettings.affinity()) {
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
        return Component.translatable(key, damageText, heartsText).withStyle(ChatFormatting.GRAY);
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
            float current = this.getter.apply(HiveMindHubScreen.this.workingSettings);
            if (Math.abs(this.displayWeight - current) > 1.0E-5F) {
                mutateFloatSetting(this.configKey, this.displayWeight);
            }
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
            if (this.displayPercent != HiveMindHubScreen.this.workingSettings.sharedMobSoundVolume()) {
                mutateIntSetting(HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME, this.displayPercent);
            }
        }
    }
}
