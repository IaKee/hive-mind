package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a Server Host/OP to toggle or reset the server-wide visitor tutorial toasts setting.
 */
public record HiveMindUpdateVisitorToastsPayload(boolean enabled) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindUpdateVisitorToastsPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "update_visitor_toasts"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUpdateVisitorToastsPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUpdateVisitorToastsPayload::write, HiveMindUpdateVisitorToastsPayload::new);

    private HiveMindUpdateVisitorToastsPayload(FriendlyByteBuf in) {
        this(in.readBoolean());
    }

    private void write(FriendlyByteBuf out) {
        out.writeBoolean(this.enabled);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUpdateVisitorToastsPayload> type() {
        return TYPE;
    }
}
