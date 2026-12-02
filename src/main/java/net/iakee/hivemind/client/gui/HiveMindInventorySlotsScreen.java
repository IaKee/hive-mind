package net.iakee.hivemind.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Dedicated visual Inventory Slot Grid editor for configuring which inventory slots (0..35),
 * equipment slots (Helmet, Chestplate, Leggings, Boots, Offhand), and Main Hand selection sync
 * are shared across a Hive vs kept personal per player.
 *
 * <p>Supports click-to-toggle, click-and-drag painting across slots, row quick-toggles,
 * presets, and explicit Save / Cancel commit semantics.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindInventorySlotsScreen extends HiveMindScreenBase {
    private static final int COLOR_HEADER_ACCENT = 0xFF34D399;
    private static final int COLOR_CARD_BG = 0xB8181E2A;
    private static final int COLOR_CARD_BORDER = 0xFF2D3545;

    private static final int COLOR_SHARED_BG = 0xD812382A;
    private static final int COLOR_SHARED_HOVER_BG = 0xEE1B4F3B;
    private static final int COLOR_SHARED_BORDER = 0xFF34D399;
    private static final int COLOR_SHARED_HOVER_BORDER = 0xFF6EE7B7;

    private static final int COLOR_PERSONAL_BG = 0xCC161B24;
    private static final int COLOR_PERSONAL_HOVER_BG = 0xDD232A38;
    private static final int COLOR_PERSONAL_BORDER = 0xFF475569;
    private static final int COLOR_PERSONAL_HOVER_BORDER = 0xFFFBBF24;

    private static final int COLOR_DISABLED_BG = 0x9912151C;
    private static final int COLOR_DISABLED_BORDER = 0xFF2A303C;

    private final @Nullable String explicitTargetHiveId;
    private final @Nullable String explicitTargetHiveDisplayName;
    private String resolvedHiveId = HiveMindData.DEFAULT_HIVE_ID;
    private String resolvedHiveDisplayName = "world";
    private HiveMindConfig.SlotSyncState baselineSlotSync;
    private HiveMindConfig.SlotSyncState draftSlotSync;
    private boolean initializedDraft = false;

    private final List<SlotTile> slotTiles = new ArrayList<>();
    private @Nullable SlotTile mainHandTile;
    private @Nullable Button row1Button;
    private @Nullable Button row2Button;
    private @Nullable Button row3Button;
    private @Nullable Button hotbarButton;
    private @Nullable Button saveButton;

    private boolean dragPainting = false;
    private boolean dragPaintValue = true;

    private int cardLeft;
    private int cardTop;
    private int cardWidth;
    private int cardHeight;
    private int gridLeft;
    private int mainGridTop;
    private int hotbarTop;
    private int armorLeft;
    private int handsLeft;
    private int slotSize;
    private int step;
    private boolean compact;

    public HiveMindInventorySlotsScreen(@Nullable Screen parent) {
        this(parent, null, null, null);
    }

    public HiveMindInventorySlotsScreen(
        @Nullable Screen parent,
        @Nullable String targetHiveId,
        @Nullable String targetHiveDisplayName,
        @Nullable HiveSettings initialSettings
    ) {
        super(Component.translatable("hivemind.slots.title"), parent);
        this.explicitTargetHiveId = targetHiveId;
        this.explicitTargetHiveDisplayName = targetHiveDisplayName;
        HiveSettings seed = initialSettings != null ? initialSettings : resolveCurrentSettings();
        this.baselineSlotSync = seed.slotSyncState();
        this.draftSlotSync = this.baselineSlotSync;
    }

    private HiveSettings resolveCurrentSettings() {
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            return ClientHiveState.getCurrentHiveSettings();
        }
        return HiveMindConfig.toHiveSettings();
    }

    private void resolveTargetContext() {
        if (this.explicitTargetHiveId != null && !this.explicitTargetHiveId.isBlank()) {
            this.resolvedHiveId = this.explicitTargetHiveId;
            this.resolvedHiveDisplayName = (this.explicitTargetHiveDisplayName != null && !this.explicitTargetHiveDisplayName.isBlank())
                ? this.explicitTargetHiveDisplayName
                : this.explicitTargetHiveId;
            return;
        }
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            this.resolvedHiveId = ClientHiveState.getCurrentHiveId();
            this.resolvedHiveDisplayName = ClientHiveState.getCurrentHiveDisplayName();
        } else {
            this.resolvedHiveId = HiveMindData.DEFAULT_HIVE_ID;
            this.resolvedHiveDisplayName = HiveMindConfig.getDefaultHiveName();
        }
    }

    @Override
    protected Component getSubtitle() {
        int invCount = Long.bitCount(this.draftSlotSync.syncedInventorySlotsMask() & HiveMindConfig.ALL_INVENTORY_SLOTS_MASK);
        int equipCount = countSyncedEquipment(this.draftSlotSync);
        String scope = ClientHiveState.isInWorld(this.minecraft)
            ? this.resolvedHiveDisplayName
            : Component.translatable("hivemind.slots.local_scope").getString();
        Component base = Component.translatable("hivemind.slots.subtitle", scope, invCount, equipCount);
        if (isDirty()) {
            return base.copy().append(Component.literal(" • ")).append(
                Component.translatable("hivemind.slots.unsaved_tag").withStyle(ChatFormatting.GOLD)
            );
        }
        return base;
    }

    @Override
    protected void init() {
        super.init();
        resolveTargetContext();
        if (!this.initializedDraft) {
            HiveSettings current = resolveCurrentSettings();
            if (this.explicitTargetHiveId == null) {
                this.baselineSlotSync = current.slotSyncState();
                this.draftSlotSync = this.baselineSlotSync;
            }
            this.initializedDraft = true;
        }

        configurePanel(416, 268, 8, 6);

        this.compact = this.panelHeight < 218 || this.panelWidth < 340;
        this.slotSize = this.compact ? 14 : 18;
        int slotGap = this.compact ? 1 : 2;
        this.step = this.slotSize + slotGap;

        int gridWidth = 9 * this.step - slotGap;
        int rowBtnWidth = this.compact ? 22 : 26;
        int sideGap = this.compact ? 6 : 10;
        int contentWidth = this.slotSize + sideGap + gridWidth + sideGap + this.slotSize + (this.compact ? 4 : 6) + rowBtnWidth;

        this.cardWidth = Math.min(this.panelWidth - 16, contentWidth + (this.compact ? 12 : 18));
        this.cardLeft = this.panelLeft + (this.panelWidth - this.cardWidth) / 2;
        int startX = this.cardLeft + (this.cardWidth - contentWidth) / 2;

        this.armorLeft = startX;
        this.gridLeft = this.armorLeft + this.slotSize + sideGap;
        this.handsLeft = this.gridLeft + gridWidth + sideGap;
        int rowButtonsLeft = this.handsLeft + this.slotSize + (this.compact ? 4 : 6);

        this.cardTop = headerBottom() + 4;
        int rowGap = this.compact ? 4 : 6;
        this.mainGridTop = this.cardTop + (this.compact ? 12 : 16);
        this.hotbarTop = this.mainGridTop + 3 * this.step - slotGap + rowGap;
        int gridBottom = this.hotbarTop + this.slotSize;
        this.cardHeight = (gridBottom - this.cardTop) + (this.compact ? 6 : 8);

        this.slotTiles.clear();
        boolean editable = canEditTarget();

        // 1. Armor column (Helmet, Chestplate, Leggings, Boots aligned with the 4 inventory rows)
        addEquipmentTile(EquipmentSlot.HEAD, this.armorLeft, this.mainGridTop, Items.IRON_HELMET, "hivemind.settings.sync_helmet", editable);
        addEquipmentTile(EquipmentSlot.CHEST, this.armorLeft, this.mainGridTop + this.step, Items.IRON_CHESTPLATE, "hivemind.settings.sync_chestplate", editable);
        addEquipmentTile(EquipmentSlot.LEGS, this.armorLeft, this.mainGridTop + 2 * this.step, Items.IRON_LEGGINGS, "hivemind.settings.sync_leggings", editable);
        addEquipmentTile(EquipmentSlot.FEET, this.armorLeft, this.hotbarTop, Items.IRON_BOOTS, "hivemind.settings.sync_boots", editable);

        // 2. Main Inventory 3x9 (slots 9..35)
        for (int row = 0; row < 3; row++) {
            int y = this.mainGridTop + row * this.step;
            for (int col = 0; col < 9; col++) {
                int slotIndex = 9 + row * 9 + col;
                int x = this.gridLeft + col * this.step;
                addInventorySlotTile(slotIndex, x, y, editable, false, row + 1, col + 1);
            }
        }

        // 3. Hotbar 1x9 (slots 0..8)
        for (int col = 0; col < 9; col++) {
            int x = this.gridLeft + col * this.step;
            addInventorySlotTile(col, x, this.hotbarTop, editable, true, 0, col + 1);
        }

        // 4. Right Hands column: Offhand + Main Hand sync
        addEquipmentTile(EquipmentSlot.OFFHAND, this.handsLeft, this.mainGridTop, Items.SHIELD, "hivemind.settings.sync_off_hand", editable);
        this.mainHandTile = new SlotTile(
            this.handsLeft,
            this.mainGridTop + this.step,
            this.slotSize,
            -1,
            null,
            true,
            Items.IRON_SWORD,
            () -> this.draftSlotSync.isMainHandSynced(),
            next -> mutateDraft(s -> s.withSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, next))
        );
        this.mainHandTile.active = editable && this.draftSlotSync.areAllHotbarSlotsSynced();
        this.addRenderableWidget(this.mainHandTile);
        this.slotTiles.add(this.mainHandTile);

        // 5. Row quick-toggle buttons (R1, R2, R3, HB)
        int btnH = this.slotSize;
        this.row1Button = createRowToggleButton(rowButtonsLeft, this.mainGridTop, rowBtnWidth, btnH, "R1", 9, 17, "hivemind.slots.row.1", editable);
        this.row2Button = createRowToggleButton(rowButtonsLeft, this.mainGridTop + this.step, rowBtnWidth, btnH, "R2", 18, 26, "hivemind.slots.row.2", editable);
        this.row3Button = createRowToggleButton(rowButtonsLeft, this.mainGridTop + 2 * this.step, rowBtnWidth, btnH, "R3", 27, 35, "hivemind.slots.row.3", editable);
        this.hotbarButton = createRowToggleButton(rowButtonsLeft, this.hotbarTop, rowBtnWidth, btnH, "HB", 0, 8, "hivemind.slots.row.hotbar", editable);

        // 6. Preset bar
        int presetY = this.cardTop + this.cardHeight + (this.compact ? 4 : 7);
        int presetH = this.compact ? 16 : 18;
        int presetGap = 4;
        int presetTotalW = this.cardWidth;
        int presetW = (presetTotalW - presetGap * 3) / 4;

        Button allBtn = Button.builder(
                Component.translatable("hivemind.slots.preset.all"),
                btn -> applyPreset(HiveMindConfig.SlotSyncState.ALL_SYNCED.withSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, this.draftSlotSync.syncMainHand()))
            )
            .bounds(this.cardLeft, presetY, presetW, presetH)
            .tooltip(Tooltip.create(Component.translatable("hivemind.slots.preset.all.tooltip")))
            .build();
        allBtn.active = editable;
        this.addRenderableWidget(allBtn);

        Button hotbarOnlyBtn = Button.builder(
                Component.translatable("hivemind.slots.preset.hotbar"),
                btn -> applyPreset(this.draftSlotSync.withSyncedInventorySlotsMask(HiveMindConfig.HOTBAR_SLOT_MASK))
            )
            .bounds(this.cardLeft + (presetW + presetGap), presetY, presetW, presetH)
            .tooltip(Tooltip.create(Component.translatable("hivemind.slots.preset.hotbar.tooltip")))
            .build();
        hotbarOnlyBtn.active = editable;
        this.addRenderableWidget(hotbarOnlyBtn);

        Button mainOnlyBtn = Button.builder(
                Component.translatable("hivemind.slots.preset.main"),
                btn -> applyPreset(this.draftSlotSync.withSyncedInventorySlotsMask(HiveMindConfig.MAIN_INVENTORY_SLOT_MASK))
            )
            .bounds(this.cardLeft + (presetW + presetGap) * 2, presetY, presetW, presetH)
            .tooltip(Tooltip.create(Component.translatable("hivemind.slots.preset.main.tooltip")))
            .build();
        mainOnlyBtn.active = editable;
        this.addRenderableWidget(mainOnlyBtn);

        Button noneBtn = Button.builder(
                Component.translatable("hivemind.slots.preset.none"),
                btn -> applyPreset(new HiveMindConfig.SlotSyncState(0L, false, false, false, false, false, false))
            )
            .bounds(this.cardLeft + (presetW + presetGap) * 3, presetY, presetW, presetH)
            .tooltip(Tooltip.create(Component.translatable("hivemind.slots.preset.none.tooltip")))
            .build();
        noneBtn.active = editable;
        this.addRenderableWidget(noneBtn);

        // 7. Footer: Save & Cancel
        int footerH = CONTROL_HEIGHT;
        int footerY = footerTop(footerH);
        int footerHalfW = (this.cardWidth - 8) / 2;
        this.saveButton = Button.builder(Component.translatable("hivemind.gui.save"), btn -> saveAndClose())
            .bounds(this.cardLeft, footerY, footerHalfW, footerH)
            .tooltip(Tooltip.create(Component.translatable("hivemind.slots.save.tooltip")))
            .build();
        this.saveButton.active = editable;
        this.addRenderableWidget(this.saveButton);

        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_CANCEL, btn -> this.onClose())
                .bounds(this.cardLeft + footerHalfW + 8, footerY, footerHalfW, footerH)
                .tooltip(Tooltip.create(Component.translatable("hivemind.slots.cancel.tooltip")))
                .build()
        );

        refreshDynamicWidgetStates();
    }

    private void addInventorySlotTile(
        int slotIndex,
        int x,
        int y,
        boolean editable,
        boolean hotbar,
        int rowNumber,
        int colNumber
    ) {
        SlotTile tile = new SlotTile(
            x,
            y,
            this.slotSize,
            slotIndex,
            null,
            false,
            null,
            () -> this.draftSlotSync.isInventorySlotSynced(slotIndex),
            next -> mutateDraft(s -> s.withInventorySlotSynced(slotIndex, next))
        );
        tile.active = editable;
        tile.hotbar = hotbar;
        tile.rowNumber = rowNumber;
        tile.colNumber = colNumber;
        this.addRenderableWidget(tile);
        this.slotTiles.add(tile);
    }

    private void addEquipmentTile(
        EquipmentSlot equipSlot,
        int x,
        int y,
        net.minecraft.world.item.Item fallbackItem,
        String labelKey,
        boolean editable
    ) {
        String configKey = switch (equipSlot) {
            case HEAD -> HiveMindConfig.KEY_SYNC_HELMET;
            case CHEST -> HiveMindConfig.KEY_SYNC_CHESTPLATE;
            case LEGS -> HiveMindConfig.KEY_SYNC_LEGGINGS;
            case FEET -> HiveMindConfig.KEY_SYNC_BOOTS;
            case OFFHAND -> HiveMindConfig.KEY_SYNC_OFF_HAND;
            default -> HiveMindConfig.KEY_SYNC_MAIN_HAND;
        };
        SlotTile tile = new SlotTile(
            x,
            y,
            this.slotSize,
            -1,
            equipSlot,
            false,
            fallbackItem,
            () -> this.draftSlotSync.isEquipmentSlotSynced(equipSlot),
            next -> mutateDraft(s -> s.withSetting(configKey, next))
        );
        tile.labelKey = labelKey;
        tile.active = editable;
        this.addRenderableWidget(tile);
        this.slotTiles.add(tile);
    }

    private Button createRowToggleButton(
        int x,
        int y,
        int w,
        int h,
        String label,
        int fromSlot,
        int toSlot,
        String tooltipKey,
        boolean editable
    ) {
        Button btn = Button.builder(Component.literal(label), ignored -> toggleSlotRange(fromSlot, toSlot))
            .bounds(x, y, w, h)
            .tooltip(Tooltip.create(Component.translatable(tooltipKey)))
            .build();
        btn.active = editable;
        this.addRenderableWidget(btn);
        return btn;
    }

    private void toggleSlotRange(int fromSlot, int toSlot) {
        boolean allOn = areAllSlotsSynced(fromSlot, toSlot);
        boolean nextValue = !allOn;
        mutateDraft(s -> {
            HiveMindConfig.SlotSyncState updated = s;
            for (int i = fromSlot; i <= toSlot; i++) {
                updated = updated.withInventorySlotSynced(i, nextValue);
            }
            return updated;
        });
    }

    private boolean areAllSlotsSynced(int fromSlot, int toSlot) {
        for (int i = fromSlot; i <= toSlot; i++) {
            if (!this.draftSlotSync.isInventorySlotSynced(i)) {
                return false;
            }
        }
        return true;
    }

    private void applyPreset(HiveMindConfig.SlotSyncState nextState) {
        this.draftSlotSync = nextState;
        refreshDynamicWidgetStates();
    }

    private void mutateDraft(java.util.function.UnaryOperator<HiveMindConfig.SlotSyncState> operator) {
        this.draftSlotSync = operator.apply(this.draftSlotSync);
        refreshDynamicWidgetStates();
    }

    private void refreshDynamicWidgetStates() {
        boolean editable = canEditTarget();
        if (this.mainHandTile != null) {
            this.mainHandTile.active = editable && this.draftSlotSync.areAllHotbarSlotsSynced();
        }
        if (this.saveButton != null) {
            this.saveButton.active = editable;
        }
        for (SlotTile tile : this.slotTiles) {
            tile.refreshTooltip();
        }
        updateRowButtonLabel(this.row1Button, "R1", 9, 17);
        updateRowButtonLabel(this.row2Button, "R2", 18, 26);
        updateRowButtonLabel(this.row3Button, "R3", 27, 35);
        updateRowButtonLabel(this.hotbarButton, "HB", 0, 8);
    }

    private void updateRowButtonLabel(@Nullable Button button, String shortLabel, int from, int to) {
        if (button == null) {
            return;
        }
        int count = 0;
        int total = to - from + 1;
        for (int i = from; i <= to; i++) {
            if (this.draftSlotSync.isInventorySlotSynced(i)) {
                count++;
            }
        }
        ChatFormatting color = count == total
            ? ChatFormatting.GREEN
            : (count == 0 ? ChatFormatting.GRAY : ChatFormatting.YELLOW);
        button.setMessage(Component.literal(shortLabel).withStyle(color));
    }

    private void saveAndClose() {
        if (!canEditTarget()) {
            this.onClose();
            return;
        }
        if (ClientHiveState.isInWorld(this.minecraft) && ClientHiveState.isSynced()) {
            ClientHiveActions.sendSettingsUpdate(
                HiveMindUpdateSettingsPayload.slotSyncDelta(
                    this.resolvedHiveId,
                    this.baselineSlotSync,
                    this.draftSlotSync
                )
            );
        } else if (!ClientHiveState.isMultiplayerSession(this.minecraft)) {
            if (!HiveMindConfig.setSlotSyncStateWithTransition(this.draftSlotSync, null)) {
                String reason = HiveMindConfig.getLastSaveErrorMessage();
                if (this.minecraft != null) {
                    this.minecraft.gui.hud.getChat().addClientSystemMessage(
                        Component.translatable("hivemind.command.settings_save_failed", reason != null ? reason : "I/O error")
                            .withStyle(ChatFormatting.RED)
                    );
                }
            }
        }
        this.onClose();
    }

    private boolean canEditTarget() {
        if (!ClientHiveState.isInWorld(this.minecraft)) {
            return true;
        }
        if (!ClientHiveState.isSynced()) {
            return false;
        }
        if (this.minecraft != null && this.minecraft.getSingleplayerServer() != null) {
            return true;
        }
        if (HiveMindData.DEFAULT_HIVE_ID.equals(this.resolvedHiveId)) {
            return ClientHiveState.isServerAdmin();
        }
        if (this.resolvedHiveId.equals(ClientHiveState.getCurrentHiveId())) {
            return ClientHiveState.canEditCurrentHiveSettings(this.minecraft);
        }
        return ClientHiveState.isServerAdmin();
    }

    private boolean isDirty() {
        return !this.draftSlotSync.equals(this.baselineSlotSync);
    }

    private boolean hasUnsyncingTransition() {
        for (int i = 0; i < HiveMindConfig.INVENTORY_SLOT_COUNT; i++) {
            if (this.baselineSlotSync.isInventorySlotSynced(i) && !this.draftSlotSync.isInventorySlotSynced(i)) {
                return true;
            }
        }
        for (EquipmentSlot slot : new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
        }) {
            if (this.baselineSlotSync.isEquipmentSlotSynced(slot) && !this.draftSlotSync.isEquipmentSlotSynced(slot)) {
                return true;
            }
        }
        return false;
    }

    private static int countSyncedEquipment(HiveMindConfig.SlotSyncState s) {
        int count = 0;
        if (s.syncHelmet()) count++;
        if (s.syncChestplate()) count++;
        if (s.syncLeggings()) count++;
        if (s.syncBoots()) count++;
        if (s.syncOffHand()) count++;
        return count;
    }

    public HiveMindConfig.SlotSyncState getDraftSlotSync() {
        return this.draftSlotSync;
    }

    @Override
    protected void onHiveStateUpdated() {
        resolveTargetContext();
        if (ClientHiveState.isSynced() && this.resolvedHiveId.equals(ClientHiveState.getCurrentHiveId())) {
            mergeLiveSlotBaseline(ClientHiveState.getCurrentHiveSettings().slotSyncState());
        }
        if (!canEditTarget() && this.saveButton != null) {
            this.saveButton.active = false;
        }
        refreshDynamicWidgetStates();
    }

    private void mergeLiveSlotBaseline(HiveMindConfig.SlotSyncState serverState) {
        HiveMindConfig.SlotSyncState oldBaseline = this.baselineSlotSync;
        HiveMindConfig.SlotSyncState localDraft = this.draftSlotSync;
        long locallyChangedInventory = oldBaseline.syncedInventorySlotsMask() ^ localDraft.syncedInventorySlotsMask();
        long mergedInventory = (serverState.syncedInventorySlotsMask() & ~locallyChangedInventory)
            | (localDraft.syncedInventorySlotsMask() & locallyChangedInventory);
        this.draftSlotSync = new HiveMindConfig.SlotSyncState(
            mergedInventory,
            mergeLiveBoolean(oldBaseline.syncMainHand(), localDraft.syncMainHand(), serverState.syncMainHand()),
            mergeLiveBoolean(oldBaseline.syncOffHand(), localDraft.syncOffHand(), serverState.syncOffHand()),
            mergeLiveBoolean(oldBaseline.syncHelmet(), localDraft.syncHelmet(), serverState.syncHelmet()),
            mergeLiveBoolean(oldBaseline.syncChestplate(), localDraft.syncChestplate(), serverState.syncChestplate()),
            mergeLiveBoolean(oldBaseline.syncLeggings(), localDraft.syncLeggings(), serverState.syncLeggings()),
            mergeLiveBoolean(oldBaseline.syncBoots(), localDraft.syncBoots(), serverState.syncBoots())
        );
        this.baselineSlotSync = serverState;
    }

    private static boolean mergeLiveBoolean(boolean oldBaseline, boolean localDraft, boolean serverValue) {
        return localDraft != oldBaseline ? localDraft : serverValue;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && canEditTarget()) {
            for (SlotTile tile : this.slotTiles) {
                if (tile.active && tile.visible && tile.isMouseOver(event.x(), event.y())) {
                    boolean nextValue = !tile.isSynced();
                    this.dragPainting = true;
                    this.dragPaintValue = nextValue;
                    tile.applyValue(nextValue);
                    tile.playDownSound(this.minecraft.getSoundManager());
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.dragPainting && event.button() == InputConstants.MOUSE_BUTTON_LEFT && canEditTarget()) {
            for (SlotTile tile : this.slotTiles) {
                if (tile.active && tile.visible && tile.isMouseOver(event.x(), event.y())) {
                    if (tile.isSynced() != this.dragPaintValue) {
                        tile.applyValue(this.dragPaintValue);
                    }
                    return true;
                }
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.dragPainting = false;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        // Subtle top emerald accent bar
        g.fill(this.panelLeft + 1, this.panelTop + 1, this.panelLeft + this.panelWidth - 1, this.panelTop + 3, COLOR_HEADER_ACCENT);

        // Inventory Grid container card
        drawBox(g, this.cardLeft, this.cardTop, this.cardWidth, this.cardHeight, COLOR_CARD_BG, COLOR_CARD_BORDER);

        // Section labels inside the card
        int labelY = this.cardTop + (this.compact ? 3 : 5);
        if (!this.compact) {
            Component armorLabel = Component.translatable("hivemind.slots.section.armor");
            int armorLabelX = Math.max(this.cardLeft + 4, this.gridLeft - this.font.width(armorLabel) - 4);
            g.text(this.font, armorLabel, armorLabelX, labelY, COLOR_TEXT_MUTED);
            g.text(this.font, Component.translatable("hivemind.slots.section.inventory"), this.gridLeft + 2, labelY, COLOR_TEXT_MUTED);
            g.text(this.font, Component.translatable("hivemind.slots.section.hands"), this.handsLeft - 2, labelY, COLOR_TEXT_MUTED);
        } else {
            int gridWidth = 9 * this.step - 1;
            String label = fitText(Component.translatable("hivemind.slots.section.inventory").getString(), gridWidth);
            g.text(this.font, label, this.gridLeft + (gridWidth - this.font.width(label)) / 2, labelY, COLOR_TEXT_MUTED);
        }

        // Subtle separator line between Main Inventory (rows 1-3) and Hotbar (row 4)
        int dividerY = this.hotbarTop - (this.compact ? 2 : 3);
        int gridRight = this.gridLeft + 9 * this.step - (this.compact ? 1 : 2);
        g.fill(this.gridLeft, dividerY, gridRight, dividerY + 1, 0x664A5568);

        // Legend & status line below preset buttons
        int legendY = this.cardTop + this.cardHeight + (this.compact ? 24 : 29);
        int boxSz = 7;
        int center = this.panelLeft + this.panelWidth / 2;
        if (!this.compact) {
            Component sharedLbl = Component.translatable("hivemind.slots.legend.shared");
            Component personalLbl = Component.translatable("hivemind.slots.legend.personal");
            Component dragLbl = Component.translatable("hivemind.slots.legend.drag");
            int totalLegendW = boxSz + 4 + this.font.width(sharedLbl)
                + 12 + boxSz + 4 + this.font.width(personalLbl)
                + 12 + this.font.width(dragLbl);
            if (totalLegendW <= this.cardWidth) {
                int lx = center - totalLegendW / 2;
                drawBox(g, lx, legendY, boxSz, boxSz, COLOR_SHARED_BG, COLOR_SHARED_BORDER);
                lx += boxSz + 4;
                g.text(this.font, sharedLbl, lx, legendY, COLOR_TEXT_ACCENT);
                lx += this.font.width(sharedLbl) + 12;

                drawBox(g, lx, legendY, boxSz, boxSz, COLOR_PERSONAL_BG, COLOR_PERSONAL_BORDER);
                lx += boxSz + 4;
                g.text(this.font, personalLbl, lx, legendY, COLOR_TEXT_MUTED);
                lx += this.font.width(personalLbl) + 12;

                g.text(this.font, dragLbl, lx, legendY, 0xFF94A3B8);
            } else {
                Component shortLegend = sharedLbl.copy().append(" / ").append(personalLbl);
                drawCenteredFittedText(g, shortLegend, legendY, this.cardWidth, COLOR_TEXT_MUTED);
            }
        }

        // Drop warning when turning off synced slots in-world
        if (ClientHiveState.isInWorld(this.minecraft) && hasUnsyncingTransition()) {
            int warnY = this.panelTop + this.panelHeight - (this.compact ? 35 : 41);
            drawCenteredFittedText(
                g,
                Component.translatable("hivemind.slots.drop_warning").withStyle(ChatFormatting.YELLOW),
                warnY,
                this.cardWidth,
                COLOR_TEXT_WARNING
            );
        } else if (!canEditTarget()) {
            int warnY = this.panelTop + this.panelHeight - (this.compact ? 35 : 41);
            drawCenteredFittedText(
                g,
                Component.translatable("hivemind.settings.non_leader_notice").withStyle(ChatFormatting.YELLOW),
                warnY,
                this.cardWidth,
                COLOR_TEXT_WARNING
            );
        }
    }

    private ItemStack resolvePreviewStack(SlotTile tile) {
        if (this.minecraft != null
            && this.minecraft.player != null
            && ClientHiveState.isInWorld(this.minecraft)
            && this.resolvedHiveId.equals(ClientHiveState.getCurrentHiveId())) {
            if (tile.inventorySlot >= 0) {
                ItemStack live = this.minecraft.player.getInventory().getItem(tile.inventorySlot);
                if (!live.isEmpty()) {
                    return live;
                }
            } else if (tile.equipSlot != null) {
                ItemStack live = this.minecraft.player.getItemBySlot(tile.equipSlot);
                if (!live.isEmpty()) {
                    return live;
                }
            }
        }
        return tile.resolveFallbackStack();
    }

    private final class SlotTile extends AbstractWidget {
        private final int inventorySlot;
        private final @Nullable EquipmentSlot equipSlot;
        private final boolean isMainHand;
        private final net.minecraft.world.item.@Nullable Item fallbackItem;
        private @Nullable ItemStack cachedFallbackStack;
        private final BooleanSupplier getter;
        private final Consumer<Boolean> setter;
        private boolean hotbar = false;
        private int rowNumber = 0;
        private int colNumber = 0;
        private String labelKey = "";

        private SlotTile(
            int x,
            int y,
            int size,
            int inventorySlot,
            @Nullable EquipmentSlot equipSlot,
            boolean isMainHand,
            net.minecraft.world.item.@Nullable Item fallbackItem,
            BooleanSupplier getter,
            Consumer<Boolean> setter
        ) {
            super(x, y, size, size, Component.empty());
            this.inventorySlot = inventorySlot;
            this.equipSlot = equipSlot;
            this.isMainHand = isMainHand;
            this.fallbackItem = fallbackItem;
            this.getter = getter;
            this.setter = setter;
            refreshTooltip();
        }

        private ItemStack resolveFallbackStack() {
            if (this.fallbackItem == null) {
                return ItemStack.EMPTY;
            }
            if (this.cachedFallbackStack != null) {
                return this.cachedFallbackStack;
            }
            // Title-screen / early init can open this screen before built-in item holder components bind.
            try {
                this.cachedFallbackStack = new ItemStack(this.fallbackItem);
                return this.cachedFallbackStack;
            } catch (RuntimeException ignored) {
                return ItemStack.EMPTY;
            }
        }

        private @Nullable String fallbackGlyph() {
            if (this.isMainHand) {
                return "M";
            }
            if (this.equipSlot == null) {
                return null;
            }
            return switch (this.equipSlot) {
                case HEAD -> "H";
                case CHEST -> "C";
                case LEGS -> "L";
                case FEET -> "B";
                case OFFHAND -> "O";
                default -> "M";
            };
        }

        boolean isSynced() {
            return this.getter.getAsBoolean();
        }

        void applyValue(boolean next) {
            if (this.active) {
                this.setter.accept(next);
            }
        }

        void refreshTooltip() {
            Component slotName;
            if (this.isMainHand) {
                slotName = Component.translatable("hivemind.settings.sync_main_hand");
            } else if (this.equipSlot != null) {
                slotName = Component.translatable(this.labelKey);
            } else if (this.hotbar) {
                slotName = Component.translatable("hivemind.slots.slot.hotbar", this.colNumber, this.inventorySlot);
            } else {
                slotName = Component.translatable("hivemind.slots.slot.main", this.rowNumber, this.colNumber, this.inventorySlot);
            }
            this.setMessage(slotName);

            boolean synced = isSynced();
            Component stateLine;
            if (this.isMainHand && !HiveMindInventorySlotsScreen.this.draftSlotSync.areAllHotbarSlotsSynced()) {
                stateLine = Component.translatable("hivemind.slots.tooltip.coupled_disabled").withStyle(ChatFormatting.GRAY);
            } else if (synced) {
                stateLine = Component.translatable("hivemind.slots.tooltip.shared").withStyle(ChatFormatting.GREEN);
            } else {
                stateLine = Component.translatable("hivemind.slots.tooltip.personal").withStyle(ChatFormatting.GOLD);
            }

            Component fullTooltip = slotName.copy()
                .append(Component.literal("\n"))
                .append(stateLine);

            ItemStack liveStack = ItemStack.EMPTY;
            if (HiveMindInventorySlotsScreen.this.minecraft != null
                && HiveMindInventorySlotsScreen.this.minecraft.player != null
                && ClientHiveState.isInWorld(HiveMindInventorySlotsScreen.this.minecraft)
                && HiveMindInventorySlotsScreen.this.resolvedHiveId.equals(ClientHiveState.getCurrentHiveId())) {
                if (this.inventorySlot >= 0) {
                    liveStack = HiveMindInventorySlotsScreen.this.minecraft.player.getInventory().getItem(this.inventorySlot);
                } else if (this.equipSlot != null) {
                    liveStack = HiveMindInventorySlotsScreen.this.minecraft.player.getItemBySlot(this.equipSlot);
                }
            }
            if (!liveStack.isEmpty()) {
                fullTooltip = fullTooltip.copy()
                    .append(Component.literal("\n"))
                    .append(Component.translatable("hivemind.slots.tooltip.item", liveStack.getHoverName()).withStyle(ChatFormatting.AQUA));
            }
            if (this.active) {
                fullTooltip = fullTooltip.copy()
                    .append(Component.literal("\n"))
                    .append(Component.translatable("hivemind.slots.tooltip.hint").withStyle(ChatFormatting.DARK_GRAY));
            }
            this.setTooltip(Tooltip.create(fullTooltip));
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (this.active && this.visible && (event.key() == InputConstants.KEY_SPACE || event.key() == InputConstants.KEY_RETURN)) {
                applyValue(!isSynced());
                playDownSound(HiveMindInventorySlotsScreen.this.minecraft.getSoundManager());
                return true;
            }
            return super.keyPressed(event);
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            int x = this.getX();
            int y = this.getY();
            int s = this.width;
            boolean hovered = this.isHoveredOrFocused();
            boolean synced = isSynced();

            int bgColor;
            int borderColor;
            if (!this.active && this.isMainHand) {
                bgColor = COLOR_DISABLED_BG;
                borderColor = COLOR_DISABLED_BORDER;
            } else if (synced) {
                bgColor = hovered ? COLOR_SHARED_HOVER_BG : COLOR_SHARED_BG;
                borderColor = hovered ? COLOR_SHARED_HOVER_BORDER : COLOR_SHARED_BORDER;
            } else {
                bgColor = hovered ? COLOR_PERSONAL_HOVER_BG : COLOR_PERSONAL_BG;
                borderColor = hovered ? COLOR_PERSONAL_HOVER_BORDER : COLOR_PERSONAL_BORDER;
            }

            drawBox(g, x, y, s, s, bgColor, borderColor);

            // Subtle inner bevel highlight
            g.fill(x + 1, y + 1, x + s - 1, y + 2, 0x22FFFFFF);
            g.fill(x + 1, y + s - 2, x + s - 1, y + s - 1, 0x33000000);

            ItemStack preview = resolvePreviewStack(this);
            if (!preview.isEmpty()) {
                float scale = (s - 2) / 16.0F;
                g.pose().pushMatrix();
                g.pose().translate(x + 1, y + 1);
                g.pose().scale(scale, scale);
                g.item(preview, 0, 0);
                g.pose().popMatrix();
                if (!synced) {
                    // Gentle dark veil over unshared equipment/items so personal state reads immediately
                    g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x6010141C);
                }
            } else if (this.hotbar) {
                String num = Integer.toString(this.colNumber);
                int textColor = synced ? 0xFFA7F3D0 : 0xFF64748B;
                int tx = x + (s - HiveMindInventorySlotsScreen.this.font.width(num)) / 2;
                int ty = y + (s - HiveMindInventorySlotsScreen.this.font.lineHeight) / 2 + 1;
                g.text(HiveMindInventorySlotsScreen.this.font, num, tx, ty, textColor, false);
            } else if (fallbackGlyph() != null) {
                String glyph = fallbackGlyph();
                int textColor = (!this.active && this.isMainHand)
                    ? 0xFF64748B
                    : (synced ? 0xFFA7F3D0 : 0xFF94A3B8);
                int tx = x + (s - HiveMindInventorySlotsScreen.this.font.width(glyph)) / 2;
                int ty = y + (s - HiveMindInventorySlotsScreen.this.font.lineHeight) / 2 + 1;
                g.text(HiveMindInventorySlotsScreen.this.font, glyph, tx, ty, textColor, false);
            } else {
                // Main inventory empty slot center dot
                int cx = x + s / 2;
                int cy = y + s / 2;
                int dotColor = synced ? 0x886EE7B7 : 0x5564748B;
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, dotColor);
            }

            // Crisp corner status indicator (top-right)
            int badgeColor = (!this.active && this.isMainHand)
                ? 0xFF475569
                : (synced ? 0xFF34D399 : 0xFFF59E0B);
            g.fill(x + s - 4, y + 2, x + s - 2, y + 4, badgeColor);

            if (hovered) {
                g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x26FFFFFF);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }
}
