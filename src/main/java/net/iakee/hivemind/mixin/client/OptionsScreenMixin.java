package net.iakee.hivemind.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.gui.HiveMindSettingsHubScreen;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin extends Screen {
    @Shadow
    @Final
    private Options options;

    protected OptionsScreenMixin(Component title) {
        super(title);
    }

    // Insert while vanilla still owns the RowHelper so keyboard order and layout reflow remain native.
    @Inject(
        method = "init",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToContents(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"
        )
    )
    private void hivemind$addModOptionsButton(CallbackInfo ci, @Local GridLayout.RowHelper helper) {
        if (this.minecraft == null) {
            return;
        }
        Button.Builder builder = Button.builder(
                Component.translatable("hivemind.options.button"),
                btn -> this.minecraft.gui.setScreen(new HiveMindSettingsHubScreen(this))
            )
            .width(308);
        if (this.minecraft.level == null) {
            builder.tooltip(Tooltip.create(Component.translatable("hivemind.options.local_scope_tooltip")));
        }
        helper.addChild(builder.build(), 2);
    }
}
