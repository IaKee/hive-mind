package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Password prompt shown when joining a password-protected Hive.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindPasswordScreen extends HiveMindScreenBase {
    private final @Nullable Screen rootParent;
    private final HiveMindStateSyncPayload.HiveSummary targetHive;
    private PasswordEditBox passwordBox;
    private boolean awaitingJoin = false;
    private @Nullable Component validationError = null;

    public HiveMindPasswordScreen(
        @Nullable Screen parent,
        @Nullable Screen rootParent,
        HiveMindStateSyncPayload.HiveSummary targetHive
    ) {
        super(Component.translatable("hivemind.gui.password.title", targetHive.displayName()), parent);
        this.rootParent = rootParent;
        this.targetHive = targetHive;
    }

    @Override
    protected void init() {
        super.init();
        int innerWidth = this.panelWidth - 24;
        int x = this.panelLeft + 12;
        String prevPwd = this.passwordBox != null ? this.passwordBox.getValue() : "";
        boolean prevMasked = this.passwordBox == null || this.passwordBox.isMasked();

        int pwdWidth = innerWidth - PASSWORD_TOGGLE_WIDTH - 4;
        this.passwordBox = new PasswordEditBox(this.font, x, this.panelTop + 56, pwdWidth, 20, Component.translatable("hivemind.gui.password.label"));
        this.passwordBox.setMaxLength(64);
        this.passwordBox.setHint(Component.translatable("hivemind.gui.password.hint"));
        this.passwordBox.setMasked(prevMasked);
        this.passwordBox.setValue(prevPwd);
        this.passwordBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.passwordBox);
        this.addRenderableWidget(createPasswordMaskToggleButton(this.passwordBox, x + pwdWidth + 4, this.panelTop + 56));

        int btnY = this.panelTop + this.panelHeight - 30;
        int thirdW = (innerWidth - 12) / 3;
        this.addRenderableWidget(
            Button.builder(Component.translatable("hivemind.gui.join"), btn -> submitJoin())
                .bounds(x, btnY, thirdW, 20)
                .build()
        );
        boolean requested = ClientHiveState.hasOutgoingJoinRequest(this.targetHive.hiveId());
        Button requestBtn = Button.builder(
            Component.translatable(requested ? "hivemind.gui.requested_short" : "hivemind.gui.request_short"),
            btn -> ClientHiveActions.runDeparture(this.minecraft, this, () -> ClientHiveActions.requestJoin(this.targetHive.hiveId()))
        ).bounds(x + thirdW + 6, btnY, thirdW, 20).build();
        requestBtn.active = !requested && !ClientHiveState.isLockedInAdminTeam();
        this.addRenderableWidget(requestBtn);
        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_CANCEL, btn -> this.onClose())
                .bounds(x + (thirdW + 6) * 2, btnY, thirdW, 20)
                .build()
        );
        this.setInitialFocus(this.passwordBox);
    }

    private void submitJoin() {
        String pwd = this.passwordBox.getValue();
        if (pwd.isBlank()) {
            this.validationError = Component.translatable("hivemind.gui.error.password_required");
            return;
        }
        ClientHiveActions.runDeparture(this.minecraft, this, () -> {
            this.awaitingJoin = true;
            ClientHiveActions.joinHive(this.targetHive.hiveId(), pwd);
        });
    }

    @Override
    protected void onHiveStateUpdated() {
        if (this.awaitingJoin && this.targetHive.hiveId().equals(ClientHiveState.getCurrentHiveId())) {
            this.awaitingJoin = false;
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(new HiveMindActiveGroupScreen(this.rootParent));
            }
            return;
        }
        this.awaitingJoin = false;
        this.rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int x = this.panelLeft + 12;
        int innerWidth = this.panelWidth - 24;
        g.text(this.font, Component.translatable("hivemind.gui.password.label"), x, this.panelTop + 44, COLOR_TEXT_MUTED);
        int nextY = drawWrappedText(g, PASSWORD_REUSE_WARNING, x, this.panelTop + 82, innerWidth, COLOR_TEXT_WARNING);
        if (this.validationError != null) {
            g.centeredText(this.font, this.validationError, this.panelLeft + this.panelWidth / 2, Math.max(nextY + 4, this.panelTop + 112), COLOR_TEXT_ERROR);
        }
    }
}
