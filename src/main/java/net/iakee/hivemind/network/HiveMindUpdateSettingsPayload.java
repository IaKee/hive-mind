package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a Hive leader or server Host/OP to update sharing settings for a target Hive.
 * Supports atomic single-setting deltas (so concurrent edits from multiple admins/leaders merge cleanly)
 * as well as full snapshots and reset-to-defaults.
 */
public record HiveMindUpdateSettingsPayload(
    String targetHiveId,
    Operation operation,
    String settingKey,
    boolean boolValue,
    int intValue,
    float floatValue,
    HiveMindConfig.MobSoundFilter mobSoundFilter,
    HiveMindConfig.MultiMemberScalingMode scalingMode,
    HiveInvitePermission invitePermission,
    HiveSettings settings,
    long changedInventorySlotsMask,
    int changedEquipmentMask
) implements CustomPacketPayload {
    public static final int SLOT_MAIN_HAND = 1;
    public static final int SLOT_OFF_HAND = 1 << 1;
    public static final int SLOT_HELMET = 1 << 2;
    public static final int SLOT_CHESTPLATE = 1 << 3;
    public static final int SLOT_LEGGINGS = 1 << 4;
    public static final int SLOT_BOOTS = 1 << 5;
    public static final int ALL_EQUIPMENT_SLOTS = (1 << 6) - 1;

    public enum Operation {
        REPLACE_ALL,
        RESET_DEFAULTS,
        SET_BOOLEAN,
        SET_INT,
        SET_FLOAT,
        SET_MOB_SOUND_FILTER,
        SET_SCALING_MODE,
        SET_INVITE_PERMISSION,
        SET_SLOT_SYNC
    }

    public static final CustomPacketPayload.Type<HiveMindUpdateSettingsPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "update_settings"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUpdateSettingsPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUpdateSettingsPayload::write, HiveMindUpdateSettingsPayload::read);

    public HiveMindUpdateSettingsPayload(
        String targetHiveId,
        Operation operation,
        String settingKey,
        boolean boolValue,
        int intValue,
        float floatValue,
        HiveMindConfig.MobSoundFilter mobSoundFilter,
        HiveMindConfig.MultiMemberScalingMode scalingMode,
        HiveInvitePermission invitePermission,
        HiveSettings settings
    ) {
        this(
            targetHiveId,
            operation,
            settingKey,
            boolValue,
            intValue,
            floatValue,
            mobSoundFilter,
            scalingMode,
            invitePermission,
            settings,
            HiveMindConfig.ALL_INVENTORY_SLOTS_MASK,
            ALL_EQUIPMENT_SLOTS
        );
    }

    public HiveMindUpdateSettingsPayload(
        String targetHiveId,
        Operation operation,
        String settingKey,
        boolean boolValue,
        int intValue,
        float floatValue,
        HiveMindConfig.MobSoundFilter mobSoundFilter,
        HiveMindConfig.MultiMemberScalingMode scalingMode,
        HiveSettings settings
    ) {
        this(
            targetHiveId,
            operation,
            settingKey,
            boolValue,
            intValue,
            floatValue,
            mobSoundFilter,
            scalingMode,
            HiveInvitePermission.ANY_MEMBER,
            settings
        );
    }

    public HiveMindUpdateSettingsPayload(String targetHiveId, HiveSettings settings) {
        this(
            targetHiveId,
            Operation.REPLACE_ALL,
            "",
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            settings != null ? settings : HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload resetDefaults(String targetHiveId) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.RESET_DEFAULTS,
            "",
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload booleanDelta(String targetHiveId, String key, boolean value) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_BOOLEAN,
            key != null ? key : "",
            value,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload intDelta(String targetHiveId, String key, int value) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_INT,
            key != null ? key : "",
            false,
            value,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload floatDelta(String targetHiveId, String key, float value) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_FLOAT,
            key != null ? key : "",
            false,
            0,
            value,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload mobSoundFilterDelta(
        String targetHiveId,
        HiveMindConfig.MobSoundFilter filter
    ) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_MOB_SOUND_FILTER,
            HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER,
            false,
            0,
            0.0F,
            filter != null ? filter : HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload scalingModeDelta(
        String targetHiveId,
        String key,
        HiveMindConfig.MultiMemberScalingMode mode
    ) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_SCALING_MODE,
            key != null ? key : "",
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            mode != null ? mode : HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload invitePermissionDelta(
        String targetHiveId,
        HiveInvitePermission permission
    ) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_INVITE_PERMISSION,
            HiveMindConfig.KEY_INVITE_PERMISSION,
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            permission != null ? permission : HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults()
        );
    }

    public static HiveMindUpdateSettingsPayload slotSyncDelta(
        String targetHiveId,
        HiveMindConfig.SlotSyncState slotSync
    ) {
        HiveMindConfig.SlotSyncState clean = slotSync != null ? slotSync : HiveMindConfig.SlotSyncState.DEFAULTS;
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_SLOT_SYNC,
            HiveMindConfig.KEY_SYNCED_INVENTORY_SLOTS,
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults().withSlotSyncState(clean),
            HiveMindConfig.ALL_INVENTORY_SLOTS_MASK,
            ALL_EQUIPMENT_SLOTS
        );
    }

    /**
     * Builds an atomic slot-grid delta. Only fields changed relative to {@code baseline} are applied by the server,
     * so a second editor changing another slot cannot be overwritten by a stale full-grid snapshot.
     */
    public static HiveMindUpdateSettingsPayload slotSyncDelta(
        String targetHiveId,
        HiveMindConfig.SlotSyncState baseline,
        HiveMindConfig.SlotSyncState draft
    ) {
        HiveMindConfig.SlotSyncState before = baseline != null ? baseline : HiveMindConfig.SlotSyncState.DEFAULTS;
        HiveMindConfig.SlotSyncState after = draft != null ? draft : before;
        int equipmentMask = 0;
        if (before.syncMainHand() != after.syncMainHand()) equipmentMask |= SLOT_MAIN_HAND;
        if (before.syncOffHand() != after.syncOffHand()) equipmentMask |= SLOT_OFF_HAND;
        if (before.syncHelmet() != after.syncHelmet()) equipmentMask |= SLOT_HELMET;
        if (before.syncChestplate() != after.syncChestplate()) equipmentMask |= SLOT_CHESTPLATE;
        if (before.syncLeggings() != after.syncLeggings()) equipmentMask |= SLOT_LEGGINGS;
        if (before.syncBoots() != after.syncBoots()) equipmentMask |= SLOT_BOOTS;
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_SLOT_SYNC,
            HiveMindConfig.KEY_SYNCED_INVENTORY_SLOTS,
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults().withSlotSyncState(after),
            (before.syncedInventorySlotsMask() ^ after.syncedInventorySlotsMask()) & HiveMindConfig.ALL_INVENTORY_SLOTS_MASK,
            equipmentMask
        );
    }

    public HiveSettings applyTo(HiveSettings current) {
        HiveSettings base = (current != null ? current : HiveSettings.defaults()).sanitized();
        return switch (this.operation) {
            case REPLACE_ALL -> (this.settings != null ? this.settings : HiveSettings.defaults()).sanitized();
            case RESET_DEFAULTS -> HiveSettings.defaults();
            case SET_BOOLEAN -> base.withBooleanSetting(this.settingKey, this.boolValue).sanitized();
            case SET_INT -> base.withIntSetting(this.settingKey, this.intValue).sanitized();
            case SET_FLOAT -> base.withFloatSetting(this.settingKey, this.floatValue).sanitized();
            case SET_MOB_SOUND_FILTER -> base.withSharedMobSoundFilter(this.mobSoundFilter).sanitized();
            case SET_SCALING_MODE -> base.withScalingModeSetting(this.settingKey, this.scalingMode).sanitized();
            case SET_INVITE_PERMISSION -> base.withInvitePermission(this.invitePermission).sanitized();
            case SET_SLOT_SYNC -> applySlotSyncDelta(base);
        };
    }

    private HiveSettings applySlotSyncDelta(HiveSettings base) {
        HiveMindConfig.SlotSyncState current = base.slotSyncState();
        HiveMindConfig.SlotSyncState desired = this.settings != null
            ? this.settings.slotSyncState()
            : HiveMindConfig.SlotSyncState.DEFAULTS;
        long changedInventory = this.changedInventorySlotsMask & HiveMindConfig.ALL_INVENTORY_SLOTS_MASK;
        int changedEquipment = this.changedEquipmentMask & ALL_EQUIPMENT_SLOTS;
        long mergedInventory = (current.syncedInventorySlotsMask() & ~changedInventory)
            | (desired.syncedInventorySlotsMask() & changedInventory);
        HiveMindConfig.SlotSyncState merged = new HiveMindConfig.SlotSyncState(
            mergedInventory,
            choose(changedEquipment, SLOT_MAIN_HAND, current.syncMainHand(), desired.syncMainHand()),
            choose(changedEquipment, SLOT_OFF_HAND, current.syncOffHand(), desired.syncOffHand()),
            choose(changedEquipment, SLOT_HELMET, current.syncHelmet(), desired.syncHelmet()),
            choose(changedEquipment, SLOT_CHESTPLATE, current.syncChestplate(), desired.syncChestplate()),
            choose(changedEquipment, SLOT_LEGGINGS, current.syncLeggings(), desired.syncLeggings()),
            choose(changedEquipment, SLOT_BOOTS, current.syncBoots(), desired.syncBoots())
        );
        return base.withSlotSyncState(merged).sanitized();
    }

    private static boolean choose(int changedMask, int field, boolean current, boolean desired) {
        return (changedMask & field) != 0 ? desired : current;
    }

    private static HiveMindUpdateSettingsPayload read(FriendlyByteBuf in) {
        String targetHiveId = in.readUtf(64);
        Operation[] ops = Operation.values();
        int opOrd = in.readVarInt();
        Operation op = (opOrd >= 0 && opOrd < ops.length) ? ops[opOrd] : Operation.REPLACE_ALL;
        return switch (op) {
            case REPLACE_ALL -> new HiveMindUpdateSettingsPayload(targetHiveId, HiveSettings.STREAM_CODEC.decode(in));
            case RESET_DEFAULTS -> resetDefaults(targetHiveId);
            case SET_BOOLEAN -> booleanDelta(targetHiveId, in.readUtf(64), in.readBoolean());
            case SET_INT -> intDelta(targetHiveId, in.readUtf(64), in.readVarInt());
            case SET_FLOAT -> floatDelta(targetHiveId, in.readUtf(64), in.readFloat());
            case SET_MOB_SOUND_FILTER -> {
                HiveMindConfig.MobSoundFilter[] filters = HiveMindConfig.MobSoundFilter.values();
                int ord = in.readVarInt();
                yield mobSoundFilterDelta(targetHiveId, (ord >= 0 && ord < filters.length) ? filters[ord] : HiveMindConfig.MobSoundFilter.ALL);
            }
            case SET_SCALING_MODE -> {
                String key = in.readUtf(64);
                HiveMindConfig.MultiMemberScalingMode[] modes = HiveMindConfig.MultiMemberScalingMode.values();
                int ord = in.readVarInt();
                yield scalingModeDelta(targetHiveId, key, (ord >= 0 && ord < modes.length) ? modes[ord] : HiveMindConfig.MultiMemberScalingMode.CAP_1X);
            }
            case SET_INVITE_PERMISSION -> invitePermissionDelta(targetHiveId, HiveInvitePermission.STREAM_CODEC.decode(in));
            case SET_SLOT_SYNC -> slotSyncDelta(
                targetHiveId,
                new HiveMindConfig.SlotSyncState(
                    in.readLong(),
                    in.readBoolean(),
                    in.readBoolean(),
                    in.readBoolean(),
                    in.readBoolean(),
                    in.readBoolean(),
                    in.readBoolean()
                ),
                in.readLong(),
                in.readVarInt()
            );
        };
    }

    private static HiveMindUpdateSettingsPayload slotSyncDelta(
        String targetHiveId,
        HiveMindConfig.SlotSyncState desired,
        long changedInventorySlotsMask,
        int changedEquipmentMask
    ) {
        return new HiveMindUpdateSettingsPayload(
            targetHiveId,
            Operation.SET_SLOT_SYNC,
            HiveMindConfig.KEY_SYNCED_INVENTORY_SLOTS,
            false,
            0,
            0.0F,
            HiveMindConfig.MobSoundFilter.ALL,
            HiveMindConfig.MultiMemberScalingMode.CAP_1X,
            HiveInvitePermission.ANY_MEMBER,
            HiveSettings.defaults().withSlotSyncState(desired),
            changedInventorySlotsMask,
            changedEquipmentMask
        );
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(this.targetHiveId != null ? this.targetHiveId : "", 64);
        Operation op = this.operation != null ? this.operation : Operation.REPLACE_ALL;
        out.writeVarInt(op.ordinal());
        switch (op) {
            case REPLACE_ALL -> HiveSettings.STREAM_CODEC.encode(out, this.settings != null ? this.settings : HiveSettings.defaults());
            case RESET_DEFAULTS -> { }
            case SET_BOOLEAN -> {
                out.writeUtf(this.settingKey != null ? this.settingKey : "", 64);
                out.writeBoolean(this.boolValue);
            }
            case SET_INT -> {
                out.writeUtf(this.settingKey != null ? this.settingKey : "", 64);
                out.writeVarInt(this.intValue);
            }
            case SET_FLOAT -> {
                out.writeUtf(this.settingKey != null ? this.settingKey : "", 64);
                out.writeFloat(this.floatValue);
            }
            case SET_MOB_SOUND_FILTER -> out.writeVarInt(
                (this.mobSoundFilter != null ? this.mobSoundFilter : HiveMindConfig.MobSoundFilter.ALL).ordinal()
            );
            case SET_SCALING_MODE -> {
                out.writeUtf(this.settingKey != null ? this.settingKey : "", 64);
                out.writeVarInt(
                    (this.scalingMode != null ? this.scalingMode : HiveMindConfig.MultiMemberScalingMode.CAP_1X).ordinal()
                );
            }
            case SET_INVITE_PERMISSION -> HiveInvitePermission.STREAM_CODEC.encode(
                out,
                this.invitePermission != null ? this.invitePermission : HiveInvitePermission.ANY_MEMBER
            );
            case SET_SLOT_SYNC -> {
                HiveMindConfig.SlotSyncState slots = this.settings != null
                    ? this.settings.slotSyncState()
                    : HiveMindConfig.SlotSyncState.DEFAULTS;
                out.writeLong(slots.syncedInventorySlotsMask());
                out.writeBoolean(slots.syncMainHand());
                out.writeBoolean(slots.syncOffHand());
                out.writeBoolean(slots.syncHelmet());
                out.writeBoolean(slots.syncChestplate());
                out.writeBoolean(slots.syncLeggings());
                out.writeBoolean(slots.syncBoots());
                out.writeLong(this.changedInventorySlotsMask & HiveMindConfig.ALL_INVENTORY_SLOTS_MASK);
                out.writeVarInt(this.changedEquipmentMask & ALL_EQUIPMENT_SLOTS);
            }
        }
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUpdateSettingsPayload> type() {
        return TYPE;
    }
}
