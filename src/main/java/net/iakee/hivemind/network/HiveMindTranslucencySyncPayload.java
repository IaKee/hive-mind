package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Syncs the set of player UUIDs currently carrying partial-affinity Translucency
 * so clients can render those players semi-transparently.
 */
public record HiveMindTranslucencySyncPayload(List<UUID> translucentPlayerIds) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindTranslucencySyncPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "translucency_sync"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindTranslucencySyncPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindTranslucencySyncPayload::write, HiveMindTranslucencySyncPayload::read);

    public HiveMindTranslucencySyncPayload {
        translucentPlayerIds = List.copyOf(translucentPlayerIds);
    }

    public static HiveMindTranslucencySyncPayload of(Collection<UUID> ids) {
        return new HiveMindTranslucencySyncPayload(new ArrayList<>(ids));
    }

    private static HiveMindTranslucencySyncPayload read(FriendlyByteBuf input) {
        int count = Math.max(0, Math.min(input.readVarInt(), 4096));
        List<UUID> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(input.readUUID());
        }
        return new HiveMindTranslucencySyncPayload(ids);
    }

    private void write(FriendlyByteBuf output) {
        output.writeVarInt(this.translucentPlayerIds.size());
        for (UUID id : this.translucentPlayerIds) {
            output.writeUUID(id);
        }
    }

    @Override
    public CustomPacketPayload.Type<HiveMindTranslucencySyncPayload> type() {
        return TYPE;
    }
}
