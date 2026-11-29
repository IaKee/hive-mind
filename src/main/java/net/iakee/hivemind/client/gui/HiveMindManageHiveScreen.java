package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Leader/Admin subscreen to update a custom Hive's privacy mode, change its password, or disband it.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindManageHiveScreen extends HiveMindScreenBase {
    private final @Nullable Screen rootParent;
    private HivePrivacyMode privacyMode;
    private PasswordEditBox passwordBox;
    private Button toggleMaskButton;
    private boolean initializedState = false;
    private @Nullable Component validationError = null;

    public HiveMindManageHiveScreen(@Nullable Screen parent, @Nullable Screen rootParent) {
        super(Component.translatable("hivemind.gui.manage_meta.title"), parent);
        this.rootParent = rootParent;
        this.privacyMode = ClientHiveState.getCurrentPrivacyMode();
    }

    @Override
    protected Component getSubtitle() {
        return Component.literal(ClientHiveState.getCurrentHiveDisplayName());
    }

    @Override
    protected void init() {
        super.init();
        if (!this.initializedState) {
            this.privacyMode = ClientHiveState.getCurrentPrivacyMode();
            this.initializedState = true;
        }
        int innerWidth = this.panelWidth - 24;
        int x = this.panelLeft + 12;

        CycleButton<HivePrivacyMode> privacyButton = CycleButton.<HivePrivacyMode>builder(
                mode -> Component.translatable(mode.translationKey()),
                this.privacyMode
            )
            .withValues(HivePrivacyMode.values())
            .create(
                x,
                this.panelTop + 46,
                innerWidth,
                20,
                Component.translatable("hivemind.gui.privacy.label"),
                (btn, mode) -> {
                    this.privacyMode = mode;
                    this.validationError = null;
                    updatePasswordBoxState();
                }
            );
        this.addRenderableWidget(privacyButton);

        String prevPwd = this.passwordBox != null ? this.passwordBox.getValue() : "";
        boolean prevMasked = this.passwordBox == null || this.passwordBox.isMasked();
        int pwdWidth = innerWidth - PASSWORD_TOGGLE_WIDTH - 4;
        this.passwordBox = new PasswordEditBox(this.font, x, this.panelTop + 83, pwdWidth, 20, Component.translatable("hivemind.gui.password.label"));
        this.passwordBox.setMaxLength(64);
        this.passwordBox.setHint(Component.translatable("hivemind.gui.password.new_hint"));
        this.passwordBox.setMasked(prevMasked);
        this.passwordBox.setValue(prevPwd);
        this.passwordBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.passwordBox);

        this.toggleMaskButton = createPasswordMaskToggleButton(this.passwordBox, x + pwdWidth + 4, this.panelTop + 83);
        this.addRenderableWidget(this.toggleMaskButton);
        updatePasswordBoxState();

        this.addRenderableWidget(
            Button.builder(Component.translatable("hivemind.gui.disband"), btn -> ClientHiveActions.confirmDisband(
                    this.minecraft,
                    this,
                    ClientHiveState.getCurrentHiveId(),
                    ClientHiveState.getCurrentHiveDisplayName()
                ))
                .bounds(x, this.panelTop + this.panelHeight - 56, innerWidth, 20)
                .build()
        );

        int halfW = (innerWidth - 6) / 2;
        int bottomY = this.panelTop + this.panelHeight - 30;
        this.addRenderableWidget(
            Button.builder(Component.translatable("hivemind.gui.save"), btn -> submitMetaUpdate())
                .bounds(x, bottomY, halfW, 20)
                .build()
        );
        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_BACK, btn -> this.onClose())
                .bounds(x + halfW + 6, bottomY, halfW, 20)
                .build()
        );
    }

    private void updatePasswordBoxState() {
        boolean showPwd = this.privacyMode == HivePrivacyMode.PASSWORD;
        if (this.passwordBox != null) {
            this.passwordBox.visible = showPwd;
            this.passwordBox.active = showPwd;
        }
        if (this.toggleMaskButton != null) {
            this.toggleMaskButton.visible = showPwd;
            this.toggleMaskButton.active = showPwd;
        }
    }

    private void submitMetaUpdate() {
        var state = ClientHiveState.getState();
        String newPwd = this.passwordBox.getValue();
        boolean hasExistingPwd = state != null && state.currentHasPassword();
        boolean changePassword = this.privacyMode == HivePrivacyMode.PASSWORD && !newPwd.isBlank();
        if (this.privacyMode == HivePrivacyMode.PASSWORD && !changePassword && !hasExistingPwd) {
            this.validationError = Component.translatable("hivemind.gui.error.password_required");
            return;
        }
        ClientHiveActions.updateHiveMeta(ClientHiveState.getCurrentHiveId(), this.privacyMode, changePassword, newPwd);
        this.onClose();
    }

    @Override
    protected void onHiveStateUpdated() {
        if (ClientHiveState.isWorldDefault() && this.minecraft != null) {
            this.minecraft.gui.setScreen(new HiveMindGroupListScreen(this.rootParent));
            return;
        }
        if (!ClientHiveState.canManageCurrentCustomHive(this.minecraft)) {
            this.onClose();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int x = this.panelLeft + 12;
        int innerWidth = this.panelWidth - 24;
        if (this.privacyMode == HivePrivacyMode.PASSWORD) {
            g.text(this.font, Component.translatable("hivemind.gui.password.label"), x, this.panelTop + 72, COLOR_TEXT_MUTED);
            drawWrappedText(g, PASSWORD_REUSE_WARNING, x, this.panelTop + 107, innerWidth, COLOR_TEXT_WARNING);
        }
        if (this.validationError != null) {
            int errorY = Math.min(this.panelTop + 134, this.panelTop + this.panelHeight - 70);
            g.centeredText(this.font, this.validationError, this.panelLeft + this.panelWidth / 2, errorY, COLOR_TEXT_ERROR);
        }
    }
}
