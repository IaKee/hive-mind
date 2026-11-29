package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.HiveMindMod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Tutorial-styled onboarding toast explaining Hive Mind status, affinity, and shared traits.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindOnboardingToast implements Toast {
    private static final Identifier BACKGROUND_SPRITE = Identifier.withDefaultNamespace("toast/tutorial");
    private static final int PADDING_TOP = 7;
    private static final int PADDING_BOTTOM = 4;
    private static final int LINE_SPACING = 11;
    private static final int TEXT_LEFT = 30;
    private static final int TEXT_WIDTH = 124;
    private static final int ICON_X = 6;
    private static final int ICON_Y = 7;
    private static final int ICON_SIZE = 18;
    private static final int TITLE_COLOR = 0xFF500050;
    private static final int BODY_COLOR = 0xFF000000;
    private static final int PROGRESS_BG_COLOR = -1;
    private static final int PROGRESS_FILL_COLOR = 0xFF005500;

    private final Icon icon;
    private final List<FormattedCharSequence> lines;
    private final int durationMs;
    private Toast.Visibility visibility = Toast.Visibility.SHOW;
    private float progress = 0.0F;
    private boolean fixedProgress = false;

    public HiveMindOnboardingToast(
        Font font,
        Icon icon,
        Component title,
        Component message,
        int durationMs
    ) {
        this.icon = icon;
        this.durationMs = Math.max(1000, durationMs);
        this.lines = new ArrayList<>(3);
        this.lines.addAll(font.split(title.copy().withColor(TITLE_COLOR), TEXT_WIDTH));
        if (message != null) {
            this.lines.addAll(font.split(message, TEXT_WIDTH));
        }
    }

    @Override
    public Toast.Visibility getWantedVisibility() {
        return this.visibility;
    }

    @Override
    public void update(ToastManager manager, long fullyVisibleForMs) {
        if (this.fixedProgress) {
            return;
        }
        this.progress = Math.min((float) fullyVisibleForMs / this.durationMs, 1.0F);
        if (fullyVisibleForMs >= this.durationMs) {
            hide();
        }
    }

    public void hide() {
        this.visibility = Toast.Visibility.HIDE;
    }

    public void setProgressForDisplay(float progress) {
        this.progress = Math.max(0.0F, Math.min(1.0F, progress));
        this.fixedProgress = true;
    }

    public float getProgressForTest() {
        return this.progress;
    }

    @Override
    public int height() {
        return PADDING_TOP + contentHeight() + PADDING_BOTTOM;
    }

    private int contentHeight() {
        return Math.max(this.lines.size(), 2) * LINE_SPACING;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long fullyVisibleForMs) {
        int totalHeight = height();
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND_SPRITE, 0, 0, width(), totalHeight);
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            this.icon.spriteId(),
            ICON_X,
            ICON_Y,
            ICON_SIZE,
            ICON_SIZE
        );

        int textHeight = this.lines.size() * LINE_SPACING;
        int textTop = PADDING_TOP + (contentHeight() - textHeight) / 2;
        for (int i = 0; i < this.lines.size(); i++) {
            graphics.text(font, this.lines.get(i), TEXT_LEFT, textTop + i * LINE_SPACING, BODY_COLOR, false);
        }

        int progressBarY = totalHeight - 4;
        graphics.fill(3, progressBarY, 157, progressBarY + 1, PROGRESS_BG_COLOR);
        graphics.fill(3, progressBarY, Math.round(3.0F + 154.0F * this.progress), progressBarY + 1, PROGRESS_FILL_COLOR);
    }

    public enum Icon {
        HIVE_LINK("toast/hive_link"),
        AFFINITY("toast/affinity"),
        SHARED_BODY("toast/shared_body"),
        HIVE_GUIDE("toast/hive_guide");

        private final Identifier sprite;

        Icon(String spritePath) {
            this.sprite = Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, spritePath);
        }

        public Identifier spriteId() {
            return this.sprite;
        }
    }
}
