package net.iakee.hivemind.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientSharedStorageState;
import net.iakee.hivemind.core.service.SharedStorageService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin<T extends AbstractContainerMenu> {
    @Shadow
    protected int leftPos;

    @Shadow
    protected int topPos;

    @Shadow
    protected int imageWidth;

    @Shadow
    @Final
    protected T menu;

    @Inject(method = "extractContents", at = @At("TAIL"))
    private void hivemind$renderSharedStorageOpenerBanner(
        GuiGraphicsExtractor graphics,
        int mouseX,
        int mouseY,
        float partialTick,
        CallbackInfo ci
    ) {
        if (!SharedStorageService.isSupportedStorageMenu(this.menu)) {
            return;
        }
        String openerName = ClientSharedStorageState.getOpenerNameForMenu(this.menu);
        if (openerName == null || openerName.isBlank()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        Component label = Component.translatable(
            "hivemind.shared_storage.opened_by",
            Component.literal(openerName).withStyle(ChatFormatting.GOLD)
        );
        int textWidth = font.width(label);
        int boxWidth = Math.max(textWidth + 14, 90);
        int boxHeight = 14;
        int boxX = this.leftPos + (this.imageWidth - boxWidth) / 2;
        int boxY = Math.max(2, this.topPos - boxHeight - 4);

        int bgColor = 0xD8141820;
        int borderColor = 0xFF56B870;
        graphics.fill(boxX, boxY, boxX + boxWidth, boxY + boxHeight, bgColor);
        graphics.fill(boxX, boxY, boxX + boxWidth, boxY + 1, borderColor);
        graphics.fill(boxX, boxY + boxHeight - 1, boxX + boxWidth, boxY + boxHeight, borderColor);
        graphics.fill(boxX, boxY, boxX + 1, boxY + boxHeight, borderColor);
        graphics.fill(boxX + boxWidth - 1, boxY, boxX + boxWidth, boxY + boxHeight, borderColor);

        graphics.centeredText(font, label, boxX + boxWidth / 2, boxY + 3, 0xFFFFFFFF);
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void hivemind$clearSharedStorageStateOnClose(CallbackInfo ci) {
        if (this.menu != null) {
            ClientSharedStorageState.clearIfContainerId(this.menu.containerId);
        }
    }
}
