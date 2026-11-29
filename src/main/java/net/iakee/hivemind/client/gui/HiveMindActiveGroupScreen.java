package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Simple Voice Chat-style active Hive management screen showing members, offline/online status,
 * leader controls (invite, promote, kick, privacy/disband, hive sharing rules), Ko-fi, and leave.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindActiveGroupScreen extends HiveMindScreenBase {
    private MemberList listWidget;
    private Button leaveButton;
    private boolean lastCanManage;
    private boolean lastCanManageRequests;
    private boolean lastCanEditRules;
    private boolean lastAllowNoHive;
    private double savedScrollAmount = 0.0D;

    public HiveMindActiveGroupScreen(@Nullable Screen parent) {
        super(Component.translatable("hivemind.gui.active.title"), parent);
    }

    @Override
    protected Component getSubtitle() {
        String hiveName = ClientHiveState.getCurrentHiveDisplayName();
        String privacy = Component.translatable(ClientHiveState.getCurrentPrivacyMode().translationKey()).getString();
        String leader = ClientHiveState.getCurrentLeaderName();
        String leaderPart = leader.isEmpty()
            ? Component.translatable("hivemind.gui.leader_none").getString()
            : Component.translatable("hivemind.gui.leader_label", leader).getString();
        return Component.literal(hiveName + " [" + privacy + "] • " + leaderPart);
    }

    @Override
    protected void init() {
        if (this.listWidget != null) {
            this.savedScrollAmount = this.listWidget.scrollAmount();
        }
        super.init();
        boolean canManage = ClientHiveState.canManageCurrentCustomHive(this.minecraft);
        boolean canManageRequests = ClientHiveState.canManageJoinRequests(this.minecraft);
        boolean canEditRules = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
        this.lastCanManage = canManage;
        this.lastCanManageRequests = canManageRequests;
        this.lastCanEditRules = canEditRules;
        this.lastAllowNoHive = ClientHiveState.isAllowNoHive();
        int footerHeight = (canManage || canManageRequests || canEditRules) ? 74 : 52;
        int listTop = this.panelTop + 38;
        int listHeight = Math.max(64, this.panelHeight - 38 - footerHeight - 6);
        int innerWidth = this.panelWidth - 16;

        this.listWidget = new MemberList(this.minecraft, innerWidth, listHeight, listTop, 28);
        this.listWidget.setX(this.panelLeft + 8);
        populateMembers(canManage, canManageRequests);
        this.listWidget.setScrollAmount(this.savedScrollAmount);
        this.addRenderableWidget(this.listWidget);

        int halfW = (innerWidth - 6) / 2;
        int thirdW = (innerWidth - 12) / 3;
        int bottomY = this.panelTop + this.panelHeight - 25;

        if (canManage || canManageRequests || canEditRules) {
            int row1Y = this.panelTop + this.panelHeight - 71;
            int row2Y = this.panelTop + this.panelHeight - 48;

            Button inviteBtn = Button.builder(
                Component.translatable("hivemind.gui.invite.button"),
                btn -> this.minecraft.gui.setScreen(new HiveMindInviteScreen(this))
            ).bounds(this.panelLeft + 8, row1Y, thirdW, 20).build();
            inviteBtn.active = canManageRequests;
            this.addRenderableWidget(inviteBtn);

            Button manageMetaBtn = Button.builder(
                Component.translatable("hivemind.gui.manage_meta.button"),
                btn -> this.minecraft.gui.setScreen(new HiveMindManageHiveScreen(this, this.parent))
            ).bounds(this.panelLeft + 8 + thirdW + 6, row1Y, thirdW, 20).build();
            manageMetaBtn.active = canManage;
            this.addRenderableWidget(manageMetaBtn);

            Button rulesBtn = Button.builder(
                Component.translatable("hivemind.gui.sharing_settings"),
                btn -> ClientHiveActions.openSharingRulesScreen(this.minecraft, this)
            ).bounds(this.panelLeft + 8 + (thirdW + 6) * 2, row1Y, thirdW, 20).build();
            rulesBtn.active = canEditRules;
            this.addRenderableWidget(rulesBtn);

            this.addRenderableWidget(
                Button.builder(
                    Component.translatable("hivemind.gui.browse_hives"),
                    btn -> this.minecraft.gui.setScreen(new HiveMindGroupListScreen(this.parent))
                ).bounds(this.panelLeft + 8, row2Y, halfW, 20).build()
            );
            this.leaveButton = createLeaveButton(this.panelLeft + 8 + halfW + 6, row2Y, halfW, 20);
            this.addRenderableWidget(this.leaveButton);
        } else {
            int rowY = this.panelTop + this.panelHeight - 48;
            this.addRenderableWidget(
                Button.builder(
                    Component.translatable("hivemind.gui.browse_hives"),
                    btn -> this.minecraft.gui.setScreen(new HiveMindGroupListScreen(this.parent))
                ).bounds(this.panelLeft + 8, rowY, halfW, 20).build()
            );
            this.leaveButton = createLeaveButton(this.panelLeft + 8 + halfW + 6, rowY, halfW, 20);
            this.addRenderableWidget(this.leaveButton);
        }

        this.addRenderableWidget(ClientHiveActions.createKofiButton(this, this.panelLeft + 8, bottomY, halfW, 20));
        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_DONE, btn -> this.onClose())
                .bounds(this.panelLeft + 8 + halfW + 6, bottomY, halfW, 20)
                .build()
        );
    }

    private void populateMembers(boolean canManage, boolean canManageRequests) {
        this.listWidget.clearMemberEntries();
        if (canManageRequests) {
            for (HiveMindStateSyncPayload.JoinRequestSummary req : ClientHiveState.getPendingJoinRequests()) {
                this.listWidget.addMemberEntry(new JoinRequestEntry(req));
            }
        }
        UUID selfUuid = this.minecraft != null && this.minecraft.player != null ? this.minecraft.player.getUUID() : null;
        for (HiveMindStateSyncPayload.MemberSummary member : ClientHiveState.getCurrentMembers()) {
            this.listWidget.addMemberEntry(new MemberEntry(member, canManage, selfUuid));
        }
    }

    private Button createLeaveButton(int x, int y, int width, int height) {
        boolean canLeave = ClientHiveState.canLeaveCurrentHive();
        Button.Builder builder = Button.builder(
            Component.translatable("hivemind.gui.leave_hive"),
            btn -> {
                if (ClientHiveState.canLeaveCurrentHive()) {
                    ClientHiveActions.confirmLeave(this.minecraft, this);
                }
            }
        ).bounds(x, y, width, height);
        if (!canLeave) {
            builder.tooltip(Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip")));
        }
        Button button = builder.build();
        button.active = canLeave;
        return button;
    }

    @Override
    protected void onHiveStateUpdated() {
        if ((!ClientHiveState.isInHive() || ClientHiveState.isWorldDefault()) && this.minecraft != null) {
            this.minecraft.gui.setScreen(new HiveMindGroupListScreen(this.parent));
            return;
        }
        boolean canManage = ClientHiveState.canManageCurrentCustomHive(this.minecraft);
        boolean canManageRequests = ClientHiveState.canManageJoinRequests(this.minecraft);
        boolean canEditRules = ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
        boolean allowNoHive = ClientHiveState.isAllowNoHive();
        if (canManage != this.lastCanManage
            || canManageRequests != this.lastCanManageRequests
            || canEditRules != this.lastCanEditRules
            || allowNoHive != this.lastAllowNoHive
            || this.listWidget == null) {
            this.rebuildWidgets();
            return;
        }
        double prevScroll = this.listWidget.scrollAmount();
        populateMembers(canManage, canManageRequests);
        this.listWidget.setScrollAmount(prevScroll);
        if (this.leaveButton != null) {
            boolean canLeave = ClientHiveState.canLeaveCurrentHive();
            this.leaveButton.active = canLeave;
            this.leaveButton.setTooltip(
                canLeave ? null : Tooltip.create(Component.translatable("hivemind.gui.locked_by_admin.tooltip"))
            );
        }
    }

    private static final class MemberList extends ContainerObjectSelectionList<MemberList.EntryBase> {
        private MemberList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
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

        public int addMemberEntry(EntryBase entry) {
            return super.addEntry(entry);
        }

        public void clearMemberEntries() {
            super.clearEntries();
        }

        private abstract static class EntryBase extends ContainerObjectSelectionList.Entry<EntryBase> {
        }
    }

    private final class JoinRequestEntry extends MemberList.EntryBase {
        private final HiveMindStateSyncPayload.JoinRequestSummary request;
        private final Button acceptButton;
        private final Button denyButton;
        private final List<Button> rowButtons;

        private JoinRequestEntry(HiveMindStateSyncPayload.JoinRequestSummary request) {
            this.request = request;
            this.acceptButton = Button.builder(
                Component.translatable("hivemind.gui.invite.accept"),
                btn -> ClientHiveActions.approveJoinRequest(this.request.requesterUuid())
            ).bounds(0, 0, 50, 18).build();
            this.denyButton = Button.builder(
                Component.translatable("hivemind.gui.invite.decline"),
                btn -> ClientHiveActions.denyJoinRequest(this.request.requesterUuid())
            ).bounds(0, 0, 50, 18).build();
            this.rowButtons = List.of(this.acceptButton, this.denyButton);
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight();

            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, COLOR_ROW_INVITE_BORDER);
            Component label = Component.translatable("hivemind.gui.join_request.row", this.request.requesterName());
            g.text(HiveMindActiveGroupScreen.this.font, label, x + 6, y + (h - 8) / 2, COLOR_TEXT_ACCENT);

            int btnY = y + (h - 18) / 2;
            this.denyButton.setPosition(x + w - 54, btnY);
            this.denyButton.extractRenderState(g, mouseX, mouseY, delta);
            this.acceptButton.setPosition(x + w - 108, btnY);
            this.acceptButton.extractRenderState(g, mouseX, mouseY, delta);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return this.rowButtons;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return this.rowButtons;
        }
    }

    private final class MemberEntry extends MemberList.EntryBase {
        private final HiveMindStateSyncPayload.MemberSummary member;
        private final @Nullable Button promoteButton;
        private final @Nullable Button kickButton;
        private final List<Button> rowButtons = new ArrayList<>(2);

        private MemberEntry(HiveMindStateSyncPayload.MemberSummary member, boolean canManage, @Nullable UUID selfUuid) {
            this.member = member;
            boolean isSelf = member.uuid().equals(selfUuid);
            if (canManage && !isSelf) {
                this.promoteButton = !member.leader()
                    ? Button.builder(
                        Component.translatable("hivemind.gui.promote_short"),
                        btn -> ClientHiveActions.confirmPromote(
                            HiveMindActiveGroupScreen.this.minecraft,
                            HiveMindActiveGroupScreen.this,
                            member.uuid(),
                            member.name(),
                            ClientHiveState.getCurrentHiveDisplayName()
                        )
                    ).bounds(0, 0, 56, 18).build()
                    : null;
                this.kickButton = Button.builder(
                    Component.translatable("hivemind.gui.kick_short"),
                    btn -> ClientHiveActions.confirmKick(
                        HiveMindActiveGroupScreen.this.minecraft,
                        HiveMindActiveGroupScreen.this,
                        member.uuid(),
                        member.name(),
                        ClientHiveState.getCurrentHiveDisplayName()
                    )
                ).bounds(0, 0, 44, 18).build();
                if (this.promoteButton != null) {
                    this.rowButtons.add(this.promoteButton);
                }
                this.rowButtons.add(this.kickButton);
            } else {
                this.promoteButton = null;
                this.kickButton = null;
            }
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight();

            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, this.member.leader() ? COLOR_ROW_ACTIVE_BORDER : COLOR_ROW_BORDER);
            int dotColor = this.member.online() ? 0xFF4ADE80 : 0xFF6B7280;
            g.fill(x + 6, y + h / 2 - 2, x + 10, y + h / 2 + 2, dotColor);

            String label = this.member.name();
            if (this.member.leader()) {
                label += " [" + Component.translatable("hivemind.gui.leader_badge").getString() + "]";
            }
            if (!this.member.online()) {
                label += " (" + Component.translatable("hivemind.gui.offline_badge").getString() + ")";
            }
            g.text(
                HiveMindActiveGroupScreen.this.font,
                label,
                x + 15,
                y + (h - 8) / 2,
                this.member.leader() ? COLOR_TEXT_GOLD : (this.member.online() ? COLOR_TEXT_PRIMARY : COLOR_TEXT_MUTED)
            );

            int btnY = y + (h - 18) / 2;
            int rightCursor = x + w - 4;
            if (this.kickButton != null) {
                rightCursor -= 44;
                this.kickButton.setPosition(rightCursor, btnY);
                this.kickButton.extractRenderState(g, mouseX, mouseY, delta);
                rightCursor -= 4;
            }
            if (this.promoteButton != null) {
                rightCursor -= 56;
                this.promoteButton.setPosition(rightCursor, btnY);
                this.promoteButton.extractRenderState(g, mouseX, mouseY, delta);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return this.rowButtons;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return this.rowButtons;
        }
    }
}
