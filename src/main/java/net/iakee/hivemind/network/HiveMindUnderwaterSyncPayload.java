package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveMindConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Syncs the shared underwater immersion toggle and whether any living member of the player's hive is underwater.
 */
public record HiveMindUnderwaterSyncPayload(boolean enabled, boolean hiveUnderwater) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindUnderwaterSyncPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "underwater_sync"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUnderwaterSyncPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUnderwaterSyncPayload::write, HiveMindUnderwaterSyncPayload::new);

    private HiveMindUnderwaterSyncPayload(FriendlyByteBuf input) {
        this(input.readBoolean(), input.readBoolean());
    }

    private void write(FriendlyByteBuf output) {
        output.writeBoolean(this.enabled);
        output.writeBoolean(this.hiveUnderwater);
    }

    public static HiveMindUnderwaterSyncPayload fromState(boolean enabled, boolean hiveUnderwater) {
        return new HiveMindUnderwaterSyncPayload(enabled, hiveUnderwater);
    }

    public static HiveMindUnderwaterSyncPayload fromState(boolean hiveUnderwater) {
        return fromState(HiveMindConfig.isUnderwaterMuffleEnabled(), hiveUnderwater);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUnderwaterSyncPayload> type() {
        return TYPE;
    }
}
