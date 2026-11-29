package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Simple Voice Chat-style Hive browser showing pending invitations, the default "world" Hive,
 * discoverable custom Hives with privacy badges, and quick access to Create / Settings / Ko-fi.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindGroupListScreen extends HiveMindScreenBase {
    private GroupList listWidget;
    private boolean lastCanViewActive;
    private boolean lastCanLeave;
    private boolean lastIsAdmin;
    private boolean lastInHive;
    private boolean lastAllowNoHive;
    private double savedScrollAmount = 0.0D;
    private @Nullable String pendingTargetHiveId = null;
    private boolean pendingFromInvite = false;

    public HiveMindGroupListScreen(@Nullable Screen parent) {
        super(Component.translatable("hivemind.gui.groups.title"), parent);
    }

    @Override
    protected Component getSubtitle() {
        if (!ClientHiveState.isInHive()) {
            return Component.translatable("hivemind.gui.groups.current_solo");
        }
        return Component.translatable("hivemind.gui.groups.current", ClientHiveState.getCurrentHiveDisplayName());
    }

    @Override
    protected void init() {
        if (this.listWidget != null) {
            this.savedScrollAmount = this.listWidget.scrollAmount();
        }
        this.pendingTargetHiveId = null;
        this.pendingFromInvite = false;
        super.init();
        int listTop = this.panelTop + 38;
        int footerHeight = 52;
        int listHeight = Math.max(70, this.panelHeight - 38 - footerHeight - 6);
        int innerWidth = this.panelWidth - 16;

        this.listWidget = new GroupList(this.minecraft, innerWidth, listHeight, listTop, 36);
        this.listWidget.setX(this.panelLeft + 8);
        populateList();
        this.listWidget.setScrollAmount(this.savedScrollAmount);
        this.addRenderableWidget(this.listWidget);

        int btnY1 = this.panelTop + this.panelHeight - 48;
        int btnY2 = this.panelTop + this.panelHeight - 25;
        int halfW = (innerWidth - 6) / 2;

        this.lastCanLeave = ClientHiveState.canLeaveCurrentHive();
        this.lastIsAdmin = ClientHiveState.isServerAdmin();
        this.lastInHive = ClientHiveState.isInHive();
        this.lastAllowNoHive = ClientHiveState.isAllowNoHive();
        Button createBtn = Button.builder(
                Component.translatable("hivemind.gui.create_hive"),
                btn -> this.minecraft.gui.setScreen(new HiveMindCreateHiveScreen(this, this.parent))
            ).bounds(this.panelLeft + 8, btnY1, halfW, 20).build();
        lockIfAdminAssigned(createBtn);
        this.addRenderableWidget(createBtn);

        boolean canViewActive = !ClientHiveState.isWorldDefault();
        this.lastCanViewActive = canViewActive;
        Button secondTopBtn = canViewActive
            ? Button.builder(
                Component.translatable("hivemind.gui.open_current"),
                btn -> this.minecraft.gui.setScreen(new HiveMindActiveGroupScreen(this.parent))
            ).bounds(this.panelLeft + 8 + halfW + 6, btnY1, halfW, 20).build()
            : Button.builder(
                Component.translatable("hivemind.gui.sharing_settings"),
                btn -> ClientHiveActions.openSharingRulesScreen(this.minecraft, this)
            ).bounds(this.panelLeft + 8 + halfW + 6, btnY1, halfW, 20).build();
        this.addRenderableWidget(secondTopBtn);

        this.addRenderableWidget(ClientHiveActions.createKofiButton(this, this.panelLeft + 8, btnY2, halfW, 20));
        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_DONE, btn -> this.onClose())
                .bounds(this.panelLeft + 8 + halfW + 6, btnY2, halfW, 20)
                .build()
        );
    }

    private void populateList() {
        this.listWidget.clearGroupEntries();
        for (HiveMindStateSyncPayload.InviteSummary invite : ClientHiveState.getPendingInvites()) {
            this.listWidget.addGroupEntry(new InviteEntry(invite));
        }
        List<HiveMindStateSyncPayload.HiveSummary> hives = ClientHiveState.getHives();
        for (HiveMindStateSyncPayload.HiveSummary hive : hives) {
            this.listWidget.addGroupEntry(new HiveEntry(hive));
        }
    }

    @Override
    protected void onHiveStateUpdated() {
        if (this.pendingTargetHiveId != null) {
            String target = this.pendingTargetHiveId;
            if (target.equals(ClientHiveState.getCurrentHiveId()) && !ClientHiveState.isWorldDefault() && this.minecraft != null) {
                this.pendingTargetHiveId = null;
                this.pendingFromInvite = false;
                this.minecraft.gui.setScreen(new HiveMindActiveGroupScreen(this.parent));
                return;
            }
            boolean clearPending = ClientHiveState.isLockedInAdminTeam();
            if (!clearPending && this.pendingFromInvite) {
                clearPending = ClientHiveState.getPendingInvites().stream().noneMatch(inv -> inv.hiveId().equals(target));
            } else if (!clearPending) {
                clearPending = ClientHiveState.getHives().stream().noneMatch(h -> h.hiveId().equals(target));
            }
            if (clearPending) {
                this.pendingTargetHiveId = null;
                this.pendingFromInvite = false;
            }
        }
        boolean canViewActive = !ClientHiveState.isWorldDefault();
        boolean canLeave = ClientHiveState.canLeaveCurrentHive();
        boolean isAdmin = ClientHiveState.isServerAdmin();
        boolean inHive = ClientHiveState.isInHive();
        boolean allowNoHive = ClientHiveState.isAllowNoHive();
        if (canViewActive != this.lastCanViewActive
            || canLeave != this.lastCanLeave
            || isAdmin != this.lastIsAdmin
            || inHive != this.lastInHive
            || allowNoHive != this.lastAllowNoHive
            || this.listWidget == null) {
            this.rebuildWidgets();
            return;
        }
        double prevScroll = this.listWidget.scrollAmount();
        populateList();
        this.listWidget.setScrollAmount(prevScroll);
    }

    /**
     * Players on an admin-assigned vanilla team cannot move themselves out of it (the server rejects it too).
     */
    private static void lockIfAdminAssigned(Button button) {
        if (ClientHiveState.isLockedInAdminTeam()) {
            button.active = false;
            button.setTooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
        }
    }

    private static final class GroupList extends ContainerObjectSelectionList<GroupList.EntryBase> {
        private GroupList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public int getRowWidth() {
            return this.width - 12;
        }

        @Override
        protected int scrollBarX() {
            return this.getX() + this.width - 6;
        }

        public void addGroupEntry(EntryBase entry) {
            super.addEntry(entry);
        }

        public void clearGroupEntries() {
            super.clearEntries();
        }

        private abstract static class EntryBase extends ContainerObjectSelectionList.Entry<EntryBase> {
        }
    }

    private final class InviteEntry extends GroupList.EntryBase {
        private final HiveMindStateSyncPayload.InviteSummary invite;
        private final Button acceptButton;
        private final Button declineButton;

        private InviteEntry(HiveMindStateSyncPayload.InviteSummary invite) {
            this.invite = invite;
            this.acceptButton = Button.builder(
                Component.translatable("hivemind.gui.invite.accept"),
                btn -> ClientHiveActions.runDeparture(HiveMindGroupListScreen.this.minecraft, HiveMindGroupListScreen.this, () -> {
                    HiveMindGroupListScreen.this.pendingTargetHiveId = this.invite.hiveId();
                    HiveMindGroupListScreen.this.pendingFromInvite = true;
                    ClientHiveActions.acceptInvite(this.invite.hiveId());
                })
            ).bounds(0, 0, 52, 20).build();
            lockIfAdminAssigned(this.acceptButton);
            this.declineButton = Button.builder(
                Component.translatable("hivemind.gui.invite.decline"),
                btn -> ClientHiveActions.declineInvite(this.invite.hiveId())
            ).bounds(0, 0, 52, 20).build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight();

            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, COLOR_ROW_INVITE_BORDER);
            g.text(
                HiveMindGroupListScreen.this.font,
                Component.translatable("hivemind.gui.invite.banner", this.invite.displayName()),
                x + 6,
                y + 5,
                COLOR_TEXT_ACCENT
            );
            String leaderText = this.invite.leaderName().isEmpty() ? "-" : this.invite.leaderName();
            g.text(
                HiveMindGroupListScreen.this.font,
                Component.translatable("hivemind.gui.leader_label", leaderText),
                x + 6,
                y + 18,
                COLOR_TEXT_MUTED
            );

            int btnY = y + (h - 20) / 2;
            this.declineButton.setPosition(x + w - 56, btnY);
            this.acceptButton.setPosition(x + w - 112, btnY);
            this.acceptButton.extractRenderState(g, mouseX, mouseY, delta);
            this.declineButton.extractRenderState(g, mouseX, mouseY, delta);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.acceptButton, this.declineButton);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.acceptButton, this.declineButton);
        }
    }

    private final class HiveEntry extends GroupList.EntryBase {
        private final HiveMindStateSyncPayload.HiveSummary hive;
        private final Button actionButton;

        private HiveEntry(HiveMindStateSyncPayload.HiveSummary hive) {
            this.hive = hive;
            this.actionButton = createActionButton();
        }

        private Button createActionButton() {
            if (this.hive.isCurrent()) {
                if (!HiveMindData.DEFAULT_HIVE_ID.equals(this.hive.hiveId())) {
                    return Button.builder(
                        Component.translatable("hivemind.gui.manage_short"),
                        btn -> HiveMindGroupListScreen.this.minecraft.gui.setScreen(
                            new HiveMindActiveGroupScreen(HiveMindGroupListScreen.this.parent)
                        )
                    ).bounds(0, 0, 68, 20).build();
                }
                if (ClientHiveState.isAllowNoHive()) {
                    return Button.builder(
                        Component.translatable("hivemind.gui.leave_short"),
                        btn -> ClientHiveActions.confirmLeave(
                            HiveMindGroupListScreen.this.minecraft,
                            HiveMindGroupListScreen.this
                        )
                    ).bounds(0, 0, 68, 20).build();
                }
                Button activeBtn = Button.builder(Component.translatable("hivemind.gui.active_badge"), btn -> {})
                    .bounds(0, 0, 68, 20)
                    .build();
                activeBtn.active = false;
                return activeBtn;
            }

            boolean isInvited = ClientHiveState.getPendingInvites().stream()
                .anyMatch(inv -> inv.hiveId().equals(this.hive.hiveId()));
            boolean isAdmin = ClientHiveState.isServerAdmin();

            if (!isAdmin && !isInvited && this.hive.privacyMode() == HivePrivacyMode.INVITE_ONLY) {
                boolean requested = ClientHiveState.hasOutgoingJoinRequest(this.hive.hiveId());
                Button requestBtn = Button.builder(
                    Component.translatable(requested ? "hivemind.gui.requested_short" : "hivemind.gui.request_short"),
                    btn -> ClientHiveActions.runDeparture(
                        HiveMindGroupListScreen.this.minecraft,
                        HiveMindGroupListScreen.this,
                        () -> ClientHiveActions.requestJoin(this.hive.hiveId())
                    )
                ).bounds(0, 0, 68, 20).build();
                if (requested) {
                    requestBtn.active = false;
                } else {
                    lockIfAdminAssigned(requestBtn);
                }
                return requestBtn;
            }
            if (!isAdmin && !isInvited && this.hive.privacyMode() == HivePrivacyMode.PASSWORD) {
                Button passwordBtn = Button.builder(
                    Component.translatable("hivemind.gui.join"),
                    btn -> HiveMindGroupListScreen.this.minecraft.gui.setScreen(
                        new HiveMindPasswordScreen(HiveMindGroupListScreen.this, HiveMindGroupListScreen.this.parent, this.hive)
                    )
                ).bounds(0, 0, 68, 20).build();
                lockIfAdminAssigned(passwordBtn);
                return passwordBtn;
            }
            Button joinBtn = Button.builder(
                Component.translatable("hivemind.gui.join"),
                btn -> ClientHiveActions.runDeparture(HiveMindGroupListScreen.this.minecraft, HiveMindGroupListScreen.this, () -> {
                    if (!HiveMindData.DEFAULT_HIVE_ID.equals(this.hive.hiveId())) {
                        HiveMindGroupListScreen.this.pendingTargetHiveId = this.hive.hiveId();
                        HiveMindGroupListScreen.this.pendingFromInvite = false;
                    }
                    ClientHiveActions.joinHive(this.hive.hiveId(), "");
                })
            ).bounds(0, 0, 68, 20).build();
            lockIfAdminAssigned(joinBtn);
            return joinBtn;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight();

            int border = this.hive.isCurrent() ? COLOR_ROW_ACTIVE_BORDER : COLOR_ROW_BORDER;
            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, border);

            Component privacy = Component.translatable(this.hive.privacyMode().translationKey());
            String title = HiveMindData.DEFAULT_HIVE_ID.equals(this.hive.hiveId())
                ? this.hive.displayName() + " (" + Component.translatable("hivemind.gui.world_default_tag").getString() + ")"
                : this.hive.displayName() + " [" + privacy.getString() + "]";

            g.text(
                HiveMindGroupListScreen.this.font,
                title,
                x + 6,
                y + 5,
                this.hive.isCurrent() ? COLOR_TEXT_ACCENT : COLOR_TEXT_PRIMARY
            );

            String leaderPart = this.hive.leaderName().isEmpty()
                ? ""
                : " • " + Component.translatable("hivemind.gui.leader_label", this.hive.leaderName()).getString();
            String sub = Component.translatable("hivemind.gui.members_count", this.hive.onlineCount(), this.hive.totalCount()).getString()
                + leaderPart;
            g.text(HiveMindGroupListScreen.this.font, sub, x + 6, y + 18, COLOR_TEXT_MUTED);

            this.actionButton.setPosition(x + w - 74, y + (h - 20) / 2);
            this.actionButton.extractRenderState(g, mouseX, mouseY, delta);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.actionButton);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.actionButton);
        }
    }
}
