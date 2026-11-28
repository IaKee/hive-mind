package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/**
 * Masked {@link EditBox} for Hive passwords. Renders characters as asterisks and hides
 * the raw value from Narrator messages while masked.
 */
@Environment(EnvType.CLIENT)
public final class PasswordEditBox extends EditBox {
    private boolean masked = true;

    public PasswordEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
        this.addFormatter((text, offset) -> this.masked
            ? FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY)
            : FormattedCharSequence.forward(text, Style.EMPTY));
    }

    public boolean isMasked() {
        return this.masked;
    }

    public void setMasked(boolean masked) {
        this.masked = masked;
    }

    public void toggleMasked() {
        this.masked = !this.masked;
    }

    @Override
    public MutableComponent createNarrationMessage() {
        String value = this.getValue();
        String spoken = this.masked ? "*".repeat(value.length()) : value;
        return Component.translatable("gui.narrate.editBox", this.getMessage(), spoken);
    }
}
