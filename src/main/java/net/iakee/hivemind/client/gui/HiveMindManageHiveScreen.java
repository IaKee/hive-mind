package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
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
        configurePanel(340, 190, 12, 8);
        if (!this.initializedState) {
            this.privacyMode = ClientHiveState.getCurrentPrivacyMode();
            this.initializedState = true;
        }
        int innerWidth = this.panelWidth - 24;
        int x = this.panelLeft + 12;
        int privacyY = headerBottom() + 5;
        int passwordLabelY = privacyY + CONTROL_HEIGHT + 6;
        int passwordY = passwordLabelY + 11;

        CycleButton<HivePrivacyMode> privacyButton = CycleButton.<HivePrivacyMode>builder(
                mode -> Component.translatable(mode.translationKey()),
                this.privacyMode
            )
            .withValues(HivePrivacyMode.values())
            .create(
                x,
                privacyY,
                innerWidth,
                CONTROL_HEIGHT,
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
        this.passwordBox = new PasswordEditBox(this.font, x, passwordY, pwdWidth, CONTROL_HEIGHT, Component.translatable("hivemind.gui.password.label"));
        this.passwordBox.setMaxLength(64);
        this.passwordBox.setHint(Component.translatable("hivemind.gui.password.new_hint"));
        this.passwordBox.setMasked(prevMasked);
        this.passwordBox.setValue(prevPwd);
        this.passwordBox.setTooltip(Tooltip.create(PASSWORD_REUSE_WARNING));
        this.passwordBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.passwordBox);

        this.toggleMaskButton = createPasswordMaskToggleButton(this.passwordBox, x + pwdWidth + 4, passwordY);
        this.addRenderableWidget(this.toggleMaskButton);
        updatePasswordBoxState();

        int bottomY = footerTop(CONTROL_HEIGHT);
        int disbandY = bottomY - CONTROL_HEIGHT - CONTROL_GAP;
        this.addRenderableWidget(
            Button.builder(Component.translatable("hivemind.gui.disband"), btn -> ClientHiveActions.confirmDisband(
                    this.minecraft,
                    this,
                    ClientHiveState.getCurrentHiveId(),
                    ClientHiveState.getCurrentHiveDisplayName()
                ))
                .bounds(x, disbandY, innerWidth, CONTROL_HEIGHT)
                .build()
        );

        int halfW = (innerWidth - 6) / 2;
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
        int privacyY = headerBottom() + 5;
        int passwordLabelY = privacyY + CONTROL_HEIGHT + 6;
        int passwordY = passwordLabelY + 11;
        int footerY = footerTop(CONTROL_HEIGHT);
        int disbandY = footerY - CONTROL_HEIGHT - CONTROL_GAP;
        if (this.privacyMode == HivePrivacyMode.PASSWORD) {
            g.text(this.font, Component.translatable("hivemind.gui.password.label"), x, passwordLabelY, COLOR_TEXT_MUTED);
            int noticeY = passwordY + CONTROL_HEIGHT + 4;
            if (this.validationError == null && disbandY - noticeY >= this.font.lineHeight * 2 + 4) {
                drawWrappedText(g, PASSWORD_REUSE_WARNING, x, noticeY, innerWidth, COLOR_TEXT_WARNING, 2);
            } else if (this.validationError == null && disbandY - noticeY >= this.font.lineHeight + 3) {
                g.text(this.font, fitText(PASSWORD_REUSE_WARNING.getString(), innerWidth), x, noticeY, COLOR_TEXT_WARNING);
            }
        }
        if (this.validationError != null) {
            drawCenteredFittedText(g, this.validationError, disbandY - 12, innerWidth, COLOR_TEXT_ERROR);
        }
    }
}
