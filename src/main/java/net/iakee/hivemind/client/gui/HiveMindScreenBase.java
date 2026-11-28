package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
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
    protected static final int COLOR_TEXT_ERROR = 0xFFF87171;

    protected final @Nullable Screen parent;
    protected int panelWidth = 310;
    protected int panelHeight = 250;
    protected int panelLeft;
    protected int panelTop;

    protected HiveMindScreenBase(Component title, @Nullable Screen parent) {
        super(title);
        this.parent = parent;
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
                if (this.minecraft != null && this.minecraft.gui.screen() == this) {
                    onHiveStateUpdated();
                }
            });
        }
    }

    protected void onHiveStateUpdated() {
        this.rebuildWidgets();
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

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
        drawBox(guiGraphics, this.panelLeft, this.panelTop, this.panelWidth, this.panelHeight, COLOR_PANEL_BG, COLOR_PANEL_BORDER);
        guiGraphics.centeredText(this.font, this.title, this.panelLeft + this.panelWidth / 2, this.panelTop + 10, COLOR_TEXT_PRIMARY);
        Component subtitle = getSubtitle();
        if (subtitle != null) {
            guiGraphics.centeredText(this.font, subtitle, this.panelLeft + this.panelWidth / 2, this.panelTop + 23, COLOR_TEXT_MUTED);
        }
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
