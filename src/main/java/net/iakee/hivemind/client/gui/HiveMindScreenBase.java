package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.DevUiHotReload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * Shared panel layout, live sync refresh, and themed card rendering helper for Hive management screens.
 */
@Environment(EnvType.CLIENT)
public abstract class HiveMindScreenBase extends Screen {
    protected static final int COLOR_PANEL_BG = 0xD8141820;
    protected static final int COLOR_PANEL_BORDER = 0xFF3E4656;
    protected static final int COLOR_ROW_BG = 0xCC1E2430;
    protected static final int COLOR_ROW_HOVER = 0xDD272F3F;
    protected static final int COLOR_ROW_ACTIVE_BORDER = 0xFF56B870;
    protected static final int COLOR_ROW_INVITE_BORDER = 0xFF4BA3E3;
    protected static final int COLOR_ROW_BORDER = 0xFF303846;
    protected static final int COLOR_TEXT_PRIMARY = 0xFFFFFFFF;
    protected static final int COLOR_TEXT_MUTED = 0xFFB0B8C8;
    protected static final int COLOR_TEXT_ACCENT = 0xFF6EE7B7;
    protected static final int COLOR_TEXT_GOLD = 0xFFFCD34D;
    protected static final int COLOR_TEXT_WARNING = 0xFFFBBF24;
    protected static final int COLOR_TEXT_ERROR = 0xFFF87171;
    protected static final int PASSWORD_TOGGLE_WIDTH = 56;
    protected static final Component PASSWORD_REUSE_WARNING = Component.translatable("hivemind.gui.password.reuse_warning");

    protected final @Nullable Screen parent;
    protected int panelWidth = 310;
    protected int panelHeight = 250;
    protected int panelLeft;
    protected int panelTop;
    private @Nullable Boolean knownAdminState;

    protected HiveMindScreenBase(Component title, @Nullable Screen parent) {
        super(title);
        this.parent = parent;
        this.knownAdminState = ClientHiveState.isSynced() ? ClientHiveState.isServerAdmin() : null;
    }

    public @Nullable Screen getParentScreen() {
        return this.parent;
    }

    @Override
    protected void init() {
        this.panelWidth = Math.min(340, Math.max(260, this.width - 24));
        this.panelHeight = Math.min(280, Math.max(200, this.height - 24));
        this.panelLeft = (this.width - this.panelWidth) / 2;
        this.panelTop = (this.height - this.panelHeight) / 2;
        ClientHiveState.setChangeListener(this::handleStateSyncUpdate);
    }

    @Override
    public void removed() {
        ClientHiveState.setChangeListener(null);
        super.removed();
    }

    protected void handleStateSyncUpdate() {
        if (this.minecraft != null) {
            this.minecraft.execute(() -> {
                if (DevUiHotReload.isActiveScreen(this.minecraft, this)) {
                    if (ClientHiveState.isSynced()) {
                        boolean nowAdmin = ClientHiveState.isServerAdmin();
                        if (Boolean.FALSE.equals(this.knownAdminState) && nowAdmin) {
                            this.knownAdminState = Boolean.TRUE;
                            this.minecraft.gui.setScreen(null);
                            return;
                        }
                        this.knownAdminState = nowAdmin;
                    }
                    onHiveStateUpdated();
                }
            });
        }
    }

    protected void onHiveStateUpdated() {
        this.rebuildWidgets();
    }

    protected void confirmAction(Component title, Component message, Runnable onConfirmed) {
        ClientHiveActions.confirmAction(this.minecraft, this, title, message, onConfirmed);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    protected @Nullable Component getSubtitle() {
        return null;
    }

    protected boolean renderPanelInBackground() {
        return false;
    }

    protected void drawPanelFrame(GuiGraphicsExtractor guiGraphics) {
        drawBox(guiGraphics, this.panelLeft, this.panelTop, this.panelWidth, this.panelHeight, COLOR_PANEL_BG, COLOR_PANEL_BORDER);
        guiGraphics.centeredText(this.font, this.title, this.panelLeft + this.panelWidth / 2, this.panelTop + 10, COLOR_TEXT_PRIMARY);
        Component subtitle = getSubtitle();
        if (subtitle != null) {
            guiGraphics.centeredText(this.font, subtitle, this.panelLeft + this.panelWidth / 2, this.panelTop + 23, COLOR_TEXT_MUTED);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(guiGraphics, mouseX, mouseY, partialTick);
        if (renderPanelInBackground()) {
            drawPanelFrame(guiGraphics);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
        if (!renderPanelInBackground()) {
            drawPanelFrame(guiGraphics);
        }
    }

    protected Button createPasswordMaskToggleButton(PasswordEditBox passwordBox, int x, int y) {
        return Button.builder(
                passwordMaskToggleLabel(passwordBox.isMasked()),
                btn -> {
                    passwordBox.toggleMasked();
                    btn.setMessage(passwordMaskToggleLabel(passwordBox.isMasked()));
                }
            )
            .bounds(x, y, PASSWORD_TOGGLE_WIDTH, 20)
            .build();
    }

    private static Component passwordMaskToggleLabel(boolean masked) {
        return Component.translatable(masked ? "hivemind.gui.password.show" : "hivemind.gui.password.hide");
    }

    protected int drawWrappedText(
        GuiGraphicsExtractor g,
        Component text,
        int x,
        int y,
        int maxWidth,
        int color
    ) {
        int currentY = y;
        for (FormattedCharSequence line : this.font.split(text, maxWidth)) {
            g.text(this.font, line, x, currentY, color);
            currentY += this.font.lineHeight + 1;
        }
        return currentY;
    }

    protected static void drawBox(
        GuiGraphicsExtractor g,
        int x,
        int y,
        int w,
        int h,
        int fillColor,
        int borderColor
    ) {
        g.fill(x, y, x + w, y + h, fillColor);
        g.fill(x, y, x + w, y + 1, borderColor);
        g.fill(x, y + h - 1, x + w, y + h, borderColor);
        g.fill(x, y, x + 1, y + h, borderColor);
        g.fill(x + w - 1, y, x + w, y + h, borderColor);
    }
}
