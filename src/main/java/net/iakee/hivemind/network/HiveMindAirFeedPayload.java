package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Notifies group clients when a member drains air bubbles underwater so teammates can see who is losing breath.
 */
public record HiveMindAirFeedPayload(
    String playerName,
    int drainedBubbles
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindAirFeedPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "air_feed"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindAirFeedPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindAirFeedPayload::write, HiveMindAirFeedPayload::new);

    private HiveMindAirFeedPayload(FriendlyByteBuf input) {
        this(
            input.readUtf(64),
            Math.max(1, input.readVarInt())
        );
    }

    private void write(FriendlyByteBuf output) {
        output.writeUtf(this.playerName != null ? this.playerName : "", 64);
        output.writeVarInt(Math.max(1, this.drainedBubbles));
    }

    @Override
    public CustomPacketPayload.Type<HiveMindAirFeedPayload> type() {
        return TYPE;
    }
}
