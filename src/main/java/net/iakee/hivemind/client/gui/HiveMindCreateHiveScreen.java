package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.core.service.HiveManagementService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Simple Voice Chat-style screen to create a new custom Hive with optional privacy mode and password.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindCreateHiveScreen extends HiveMindScreenBase {
    private final @Nullable Screen rootParent;
    private EditBox nameBox;
    private PasswordEditBox passwordBox;
    private Button toggleMaskButton;
    private HivePrivacyMode privacyMode = HivePrivacyMode.OPEN;
    private @Nullable Component validationError = null;
    private boolean awaitingCreation = false;

    public HiveMindCreateHiveScreen(@Nullable Screen parent, @Nullable Screen rootParent) {
        super(Component.translatable("hivemind.gui.create.title"), parent);
        this.rootParent = rootParent;
    }

    @Override
    protected void init() {
        super.init();
        int innerWidth = this.panelWidth - 24;
        int x = this.panelLeft + 12;

        String prevName = this.nameBox != null ? this.nameBox.getValue() : "";
        String prevPwd = this.passwordBox != null ? this.passwordBox.getValue() : "";
        boolean prevMasked = this.passwordBox == null || this.passwordBox.isMasked();

        this.nameBox = new EditBox(this.font, x, this.panelTop + 40, innerWidth, 20, Component.translatable("hivemind.gui.create.name_label"));
        this.nameBox.setMaxLength(32);
        this.nameBox.setHint(Component.translatable("hivemind.gui.create.name_hint"));
        this.nameBox.setValue(prevName);
        this.nameBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.nameBox);

        CycleButton<HivePrivacyMode> privacyButton = CycleButton.<HivePrivacyMode>builder(
                mode -> Component.translatable(mode.translationKey()),
                this.privacyMode
            )
            .withValues(HivePrivacyMode.values())
            .create(
                x,
                this.panelTop + 68,
                innerWidth,
                20,
                Component.translatable("hivemind.gui.privacy.label"),
                (btn, mode) -> {
                    this.privacyMode = mode;
                    this.validationError = null;
                    updatePasswordVisibility();
                }
            );
        this.addRenderableWidget(privacyButton);

        int pwdWidth = innerWidth - PASSWORD_TOGGLE_WIDTH - 4;
        this.passwordBox = new PasswordEditBox(this.font, x, this.panelTop + 104, pwdWidth, 20, Component.translatable("hivemind.gui.password.label"));
        this.passwordBox.setMaxLength(64);
        this.passwordBox.setHint(Component.translatable("hivemind.gui.password.hint"));
        this.passwordBox.setMasked(prevMasked);
        this.passwordBox.setValue(prevPwd);
        this.passwordBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.passwordBox);

        this.toggleMaskButton = createPasswordMaskToggleButton(this.passwordBox, x + pwdWidth + 4, this.panelTop + 104);
        this.addRenderableWidget(this.toggleMaskButton);
        updatePasswordVisibility();

        int btnY = this.panelTop + this.panelHeight - 30;
        int halfW = (innerWidth - 6) / 2;
        this.addRenderableWidget(
            Button.builder(Component.translatable("hivemind.gui.create.confirm"), btn -> submitCreate())
                .bounds(x, btnY, halfW, 20)
                .build()
        );
        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_CANCEL, btn -> this.onClose())
                .bounds(x + halfW + 6, btnY, halfW, 20)
                .build()
        );
        this.setInitialFocus(this.nameBox);
    }

    private void updatePasswordVisibility() {
        boolean showPassword = this.privacyMode == HivePrivacyMode.PASSWORD;
        if (this.passwordBox != null) {
            this.passwordBox.visible = showPassword;
            this.passwordBox.active = showPassword;
        }
        if (this.toggleMaskButton != null) {
            this.toggleMaskButton.visible = showPassword;
            this.toggleMaskButton.active = showPassword;
        }
    }

    private void submitCreate() {
        String normalized = HiveManagementService.normalizeTeamName(this.nameBox.getValue());
        if (normalized == null) {
            this.validationError = Component.translatable("hivemind.gui.error.invalid_name");
            return;
        }
        String password = this.privacyMode == HivePrivacyMode.PASSWORD ? this.passwordBox.getValue() : "";
        if (this.privacyMode == HivePrivacyMode.PASSWORD && password.isBlank()) {
            this.validationError = Component.translatable("hivemind.gui.error.password_required");
            return;
        }
        HivePrivacyMode mode = this.privacyMode;
        ClientHiveActions.runDeparture(this.minecraft, this, () -> {
            this.awaitingCreation = true;
            ClientHiveActions.createHive(normalized, mode, password);
        });
    }

    @Override
    protected void onHiveStateUpdated() {
        if (this.awaitingCreation && !ClientHiveState.isWorldDefault()) {
            this.awaitingCreation = false;
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new HiveMindActiveGroupScreen(this.rootParent));
            }
            return;
        }
        this.awaitingCreation = false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int x = this.panelLeft + 12;
        int innerWidth = this.panelWidth - 24;
        g.text(this.font, Component.translatable("hivemind.gui.create.name_label"), x, this.panelTop + 29, COLOR_TEXT_MUTED);
        if (this.privacyMode == HivePrivacyMode.PASSWORD) {
            g.text(this.font, Component.translatable("hivemind.gui.password.label"), x, this.panelTop + 93, COLOR_TEXT_MUTED);
            drawWrappedText(g, PASSWORD_REUSE_WARNING, x, this.panelTop + 128, innerWidth, COLOR_TEXT_WARNING);
        }
        if (this.validationError != null) {
            g.centeredText(this.font, this.validationError, this.panelLeft + this.panelWidth / 2, this.panelTop + this.panelHeight - 44, COLOR_TEXT_ERROR);
        }
    }
}
