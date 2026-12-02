package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Simple Voice Chat-style searchable player invitation screen for the active Hive.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindInviteScreen extends HiveMindScreenBase {
    private EditBox searchBox;
    private PlayerList listWidget;
    private String searchQuery = "";

    public HiveMindInviteScreen(@Nullable Screen parent) {
        super(Component.translatable("hivemind.gui.invite.title"), parent);
    }

    @Override
    protected Component getSubtitle() {
        return Component.literal(ClientHiveState.getCurrentHiveDisplayName());
    }

    @Override
    protected void init() {
        super.init();
        configurePanel(360, 260, 12, 8);
        int innerWidth = this.panelWidth - 16;
        int x = this.panelLeft + 8;
        int searchY = headerBottom() + 4;

        this.searchBox = new EditBox(this.font, x, searchY, innerWidth, CONTROL_HEIGHT, Component.translatable("hivemind.gui.invite.search_hint"));
        this.searchBox.setHint(Component.translatable("hivemind.gui.invite.search_hint"));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(query -> {
            this.searchQuery = query != null ? query : "";
            populatePlayers();
        });
        this.addRenderableWidget(this.searchBox);

        int footerY = footerTop(CONTROL_HEIGHT);
        int listTop = searchY + CONTROL_HEIGHT + CONTROL_GAP;
        int listHeight = Math.max(TWO_LINE_CARD_ROW_HEIGHT, footerY - CONTROL_GAP - listTop);
        this.listWidget = new PlayerList(this.minecraft, innerWidth, listHeight, listTop, TWO_LINE_CARD_ROW_HEIGHT);
        this.listWidget.setX(x);
        populatePlayers();
        this.addRenderableWidget(this.listWidget);

        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_BACK, btn -> this.onClose())
                .bounds(x, footerY, innerWidth, CONTROL_HEIGHT)
                .build()
        );
    }

    private void populatePlayers() {
        this.listWidget.clearPlayerEntries();
        String filter = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        for (HiveMindStateSyncPayload.PlayerSummary player : ClientHiveState.getInvitablePlayers()) {
            if (filter.isEmpty() || player.name().toLowerCase(Locale.ROOT).contains(filter)) {
                this.listWidget.addPlayerEntry(new PlayerEntry(player));
            }
        }
    }

    @Override
    protected void onHiveStateUpdated() {
        if (!ClientHiveState.canManageJoinRequests(this.minecraft) && this.minecraft != null) {
            this.minecraft.gui.setScreen(new HiveMindGroupListScreen(this.parent));
            return;
        }
        if (this.listWidget == null) {
            this.rebuildWidgets();
            return;
        }
        double prevScroll = this.listWidget.scrollAmount();
        populatePlayers();
        this.listWidget.setScrollAmount(prevScroll);
    }

    private static final class PlayerList extends ContainerObjectSelectionList<PlayerEntry> {
        private PlayerList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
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

        public void addPlayerEntry(PlayerEntry entry) {
            super.addEntry(entry);
        }

        public void clearPlayerEntries() {
            super.clearEntries();
        }
    }

    private final class PlayerEntry extends ContainerObjectSelectionList.Entry<PlayerEntry> {
        private final HiveMindStateSyncPayload.PlayerSummary player;
        private final Button inviteButton;

        private PlayerEntry(HiveMindStateSyncPayload.PlayerSummary player) {
            this.player = player;
            this.inviteButton = Button.builder(
                Component.translatable("hivemind.gui.invite.send"),
                btn -> {
                    ClientHiveActions.invitePlayer(player.uuid());
                    btn.active = false;
                }
            ).bounds(0, 0, 56, 18).build();
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = this.getContentX();
            int y = this.getContentY();
            int w = this.getContentWidth();
            int h = this.getContentHeight() - CARD_ROW_GAP;
            int textWidth = Math.max(20, w - 72);

            drawBox(g, x, y, w, h, hovered ? COLOR_ROW_HOVER : COLOR_ROW_BG, COLOR_ROW_BORDER);
            g.text(HiveMindInviteScreen.this.font, fitText(this.player.name(), textWidth), x + 6, y + 5, COLOR_TEXT_PRIMARY);
            g.text(
                HiveMindInviteScreen.this.font,
                fitText(
                    Component.translatable("hivemind.gui.invite.player_hive", this.player.currentHiveDisplayName()).getString(),
                    textWidth
                ),
                x + 6,
                y + 17,
                COLOR_TEXT_MUTED
            );

            this.inviteButton.setPosition(x + w - 60, y + (h - 18) / 2);
            this.inviteButton.extractRenderState(g, mouseX, mouseY, delta);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(this.inviteButton);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(this.inviteButton);
        }
    }
}
