package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a Hive leader or server Host/OP to update sharing settings for a target Hive.
 */
public record HiveMindUpdateSettingsPayload(
    String targetHiveId,
    HiveSettings settings
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindUpdateSettingsPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "update_settings"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUpdateSettingsPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUpdateSettingsPayload::write, HiveMindUpdateSettingsPayload::new);

    private HiveMindUpdateSettingsPayload(FriendlyByteBuf in) {
        this(in.readUtf(64), HiveSettings.STREAM_CODEC.decode(in));
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(this.targetHiveId != null ? this.targetHiveId : "", 64);
        HiveSettings.STREAM_CODEC.encode(out, this.settings != null ? this.settings : HiveSettings.defaults());
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUpdateSettingsPayload> type() {
        return TYPE;
    }
}
