package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a player to create a new custom Hive.
 */
public record HiveMindCreateHivePayload(
    String name,
    HivePrivacyMode privacyMode,
    String password
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindCreateHivePayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "create_hive"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindCreateHivePayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindCreateHivePayload::write, HiveMindCreateHivePayload::new);

    private HiveMindCreateHivePayload(FriendlyByteBuf in) {
        this(in.readUtf(64), HivePrivacyMode.STREAM_CODEC.decode(in), in.readUtf(64));
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(this.name != null ? this.name : "", 64);
        HivePrivacyMode.STREAM_CODEC.encode(out, this.privacyMode != null ? this.privacyMode : HivePrivacyMode.OPEN);
        out.writeUtf(this.password != null ? this.password : "", 64);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindCreateHivePayload> type() {
        return TYPE;
    }
}
