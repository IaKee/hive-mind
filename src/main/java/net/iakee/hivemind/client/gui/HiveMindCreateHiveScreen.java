package net.iakee.hivemind.client.gui;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.core.HivePhoneticNames;
import net.iakee.hivemind.core.service.HiveManagementService;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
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
        configurePanel(340, 180, 12, 8);
        int innerWidth = this.panelWidth - 24;
        int x = this.panelLeft + 12;
        int nameLabelY = headerBottom() + 3;
        int nameBoxY = nameLabelY + 11;
        int privacyY = nameBoxY + CONTROL_HEIGHT + 8;
        int passwordLabelY = privacyY + CONTROL_HEIGHT + 6;
        int passwordBoxY = passwordLabelY + 11;

        String prevName = this.nameBox != null ? this.nameBox.getValue() : nextPhoneticSuggestion();
        String prevPwd = this.passwordBox != null ? this.passwordBox.getValue() : "";
        boolean prevMasked = this.passwordBox == null || this.passwordBox.isMasked();

        this.nameBox = new EditBox(this.font, x, nameBoxY, innerWidth, CONTROL_HEIGHT, Component.translatable("hivemind.gui.create.name_label"));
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
                privacyY,
                innerWidth,
                CONTROL_HEIGHT,
                Component.translatable("hivemind.gui.privacy.label"),
                (btn, mode) -> {
                    this.privacyMode = mode;
                    this.validationError = null;
                    updatePasswordVisibility();
                }
            );
        this.addRenderableWidget(privacyButton);

        int pwdWidth = innerWidth - PASSWORD_TOGGLE_WIDTH - 4;
        this.passwordBox = new PasswordEditBox(this.font, x, passwordBoxY, pwdWidth, CONTROL_HEIGHT, Component.translatable("hivemind.gui.password.label"));
        this.passwordBox.setMaxLength(64);
        this.passwordBox.setHint(Component.translatable("hivemind.gui.password.hint"));
        this.passwordBox.setMasked(prevMasked);
        this.passwordBox.setValue(prevPwd);
        this.passwordBox.setTooltip(Tooltip.create(PASSWORD_REUSE_WARNING));
        this.passwordBox.setResponder(v -> this.validationError = null);
        this.addRenderableWidget(this.passwordBox);

        this.toggleMaskButton = createPasswordMaskToggleButton(this.passwordBox, x + pwdWidth + 4, passwordBoxY);
        this.addRenderableWidget(this.toggleMaskButton);
        updatePasswordVisibility();

        int btnY = footerTop(CONTROL_HEIGHT);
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

    private static String nextPhoneticSuggestion() {
        Set<String> taken = new HashSet<>();
        for (HiveMindStateSyncPayload.HiveSummary hive : ClientHiveState.getHives()) {
            if (!hive.hiveId().isBlank()) {
                taken.add(hive.hiveId().toLowerCase(Locale.ROOT));
            }
            if (!hive.displayName().isBlank()) {
                taken.add(hive.displayName().toLowerCase(Locale.ROOT));
            }
        }
        return HivePhoneticNames.nextAvailableName(taken);
    }

    private void submitCreate() {
        String raw = this.nameBox.getValue().trim();
        final String resolvedName;
        if (raw.isEmpty()) {
            resolvedName = "";
        } else {
            String normalized = HiveManagementService.normalizeDisplayName(raw);
            if (normalized == null) {
                this.validationError = Component.translatable("hivemind.gui.error.invalid_name");
                return;
            }
            resolvedName = normalized;
        }
        String password = this.privacyMode == HivePrivacyMode.PASSWORD ? this.passwordBox.getValue() : "";
        if (this.privacyMode == HivePrivacyMode.PASSWORD && password.isBlank()) {
            this.validationError = Component.translatable("hivemind.gui.error.password_required");
            return;
        }
        HivePrivacyMode mode = this.privacyMode;
        ClientHiveActions.runDeparture(this.minecraft, this, () -> {
            this.awaitingCreation = true;
            ClientHiveActions.createHive(resolvedName, mode, password);
        });
    }

    @Override
    protected void onHiveStateUpdated() {
        if (this.awaitingCreation && ClientHiveState.isInHive() && !ClientHiveState.isWorldDefault()) {
            this.awaitingCreation = false;
            if (this.minecraft != null) {
                this.minecraft.gui.setScreen(ClientHiveActions.createPrimaryHiveScreen(this.rootParent));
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
        int nameLabelY = headerBottom() + 3;
        int privacyY = nameLabelY + 11 + CONTROL_HEIGHT + 8;
        int passwordLabelY = privacyY + CONTROL_HEIGHT + 6;
        int passwordBoxY = passwordLabelY + 11;
        int footerY = footerTop(CONTROL_HEIGHT);
        g.text(this.font, fitText(Component.translatable("hivemind.gui.create.name_label").getString(), innerWidth), x, nameLabelY, COLOR_TEXT_MUTED);
        if (this.privacyMode == HivePrivacyMode.PASSWORD) {
            g.text(this.font, Component.translatable("hivemind.gui.password.label"), x, passwordLabelY, COLOR_TEXT_MUTED);
            int noticeY = passwordBoxY + CONTROL_HEIGHT + 4;
            if (footerY - noticeY >= this.font.lineHeight * 2 + 4) {
                drawWrappedText(g, PASSWORD_REUSE_WARNING, x, noticeY, innerWidth, COLOR_TEXT_WARNING, 2);
            } else if (footerY - noticeY >= this.font.lineHeight + 2) {
                g.text(this.font, fitText(PASSWORD_REUSE_WARNING.getString(), innerWidth), x, noticeY, COLOR_TEXT_WARNING);
            }
        } else {
            String hintKey = this.privacyMode == HivePrivacyMode.INVITE_ONLY
                ? "hivemind.gui.privacy.invite_only_hint"
                : "hivemind.gui.privacy.open_hint";
            drawWrappedText(g, Component.translatable(hintKey), x, passwordLabelY, innerWidth, COLOR_TEXT_MUTED, 2);
        }
        if (this.validationError != null) {
            drawCenteredFittedText(g, this.validationError, footerY - 12, innerWidth, COLOR_TEXT_ERROR);
        }
    }
}
