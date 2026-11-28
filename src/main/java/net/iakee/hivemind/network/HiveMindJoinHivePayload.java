package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a player to join an existing Hive (with optional password).
 */
public record HiveMindJoinHivePayload(
    String hiveId,
    String password
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindJoinHivePayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "join_hive"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindJoinHivePayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindJoinHivePayload::write, HiveMindJoinHivePayload::new);

    private HiveMindJoinHivePayload(FriendlyByteBuf in) {
        this(in.readUtf(64), in.readUtf(64));
    }

    private void write(FriendlyByteBuf out) {
        out.writeUtf(this.hiveId != null ? this.hiveId : "", 64);
        out.writeUtf(this.password != null ? this.password : "", 64);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindJoinHivePayload> type() {
        return TYPE;
    }
}
