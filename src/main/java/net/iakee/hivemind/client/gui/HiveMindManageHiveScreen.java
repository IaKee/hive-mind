package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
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
    private EditBox passwordBox;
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
        this.passwordBox = new EditBox(this.font, x, this.panelTop + 86, innerWidth, 20, Component.translatable("hivemind.gui.password.label"));
        this.passwordBox.setMaxLength(64);
        this.passwordBox.setHint(Component.translatable("hivemind.gui.password.new_hint"));
        this.passwordBox.setValue(prevPwd);
        this.passwordBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.passwordBox);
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
        if (this.passwordBox != null) {
            boolean showPwd = this.privacyMode == HivePrivacyMode.PASSWORD;
            this.passwordBox.visible = showPwd;
            this.passwordBox.active = showPwd;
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
        this.rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (this.privacyMode == HivePrivacyMode.PASSWORD) {
            g.text(this.font, Component.translatable("hivemind.gui.password.label"), this.panelLeft + 12, this.panelTop + 74, COLOR_TEXT_MUTED);
        }
        if (this.validationError != null) {
            g.centeredText(this.font, this.validationError, this.panelLeft + this.panelWidth / 2, this.panelTop + 114, COLOR_TEXT_ERROR);
        }
    }
}
