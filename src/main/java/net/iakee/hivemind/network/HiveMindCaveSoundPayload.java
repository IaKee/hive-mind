package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Reports a client-triggered ambient mood (cave/eerie) sound to the server so it can be propagated to the group.
 */
public record HiveMindCaveSoundPayload(
    Identifier soundId,
    double offsetX,
    double offsetY,
    double offsetZ,
    long seed
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindCaveSoundPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "cave_sound"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindCaveSoundPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindCaveSoundPayload::write, HiveMindCaveSoundPayload::read);

    private static HiveMindCaveSoundPayload read(FriendlyByteBuf input) {
        return new HiveMindCaveSoundPayload(
            input.readIdentifier(),
            input.readDouble(),
            input.readDouble(),
            input.readDouble(),
            input.readLong()
        );
    }

    private void write(FriendlyByteBuf output) {
        output.writeIdentifier(this.soundId);
        output.writeDouble(this.offsetX);
        output.writeDouble(this.offsetY);
        output.writeDouble(this.offsetZ);
        output.writeLong(this.seed);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindCaveSoundPayload> type() {
        return TYPE;
    }
}
