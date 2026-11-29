package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C request sent when an administrator runs {@code /hivemind settings [hive <id>] slots ui}
 * to open the visual Inventory Slot Grid configuration screen in-game.
 */
public record HiveMindOpenSlotGridPayload(
    String targetHiveId,
    String targetHiveDisplayName,
    HiveSettings settings
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindOpenSlotGridPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "open_slot_grid"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindOpenSlotGridPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindOpenSlotGridPayload::write, HiveMindOpenSlotGridPayload::read);

    private static HiveMindOpenSlotGridPayload read(FriendlyByteBuf in) {
        String hiveId = in.readUtf(HiveMindStateSyncPayload.MAX_TEXT_LENGTH);
        String displayName = in.readUtf(HiveMindStateSyncPayload.MAX_TEXT_LENGTH);
        HiveSettings settings = HiveSettings.STREAM_CODEC.decode(in);
        return new HiveMindOpenSlotGridPayload(hiveId, displayName, settings);
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(HiveMindStateSyncPayload.clip(this.targetHiveId), HiveMindStateSyncPayload.MAX_TEXT_LENGTH);
        out.writeUtf(HiveMindStateSyncPayload.clip(this.targetHiveDisplayName), HiveMindStateSyncPayload.MAX_TEXT_LENGTH);
        HiveSettings.STREAM_CODEC.encode(out, this.settings != null ? this.settings : HiveSettings.defaults());
    }

    @Override
    public CustomPacketPayload.Type<HiveMindOpenSlotGridPayload> type() {
        return TYPE;
    }
}
