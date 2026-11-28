package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a Hive leader (or server admin) to update a custom Hive's privacy mode and password.
 */
public record HiveMindUpdateHiveMetaPayload(
    String hiveId,
    HivePrivacyMode privacyMode,
    boolean changePassword,
    String newPassword
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindUpdateHiveMetaPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "update_hive_meta"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUpdateHiveMetaPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUpdateHiveMetaPayload::write, HiveMindUpdateHiveMetaPayload::new);

    private HiveMindUpdateHiveMetaPayload(FriendlyByteBuf in) {
        this(
            in.readUtf(64),
            HivePrivacyMode.STREAM_CODEC.decode(in),
            in.readBoolean(),
            in.readUtf(64)
        );
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(this.hiveId != null ? this.hiveId : "", 64);
        HivePrivacyMode.STREAM_CODEC.encode(out, this.privacyMode != null ? this.privacyMode : HivePrivacyMode.OPEN);
        out.writeBoolean(this.changePassword);
        out.writeUtf(this.newPassword != null ? this.newPassword : "", 64);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUpdateHiveMetaPayload> type() {
        return TYPE;
    }
}
