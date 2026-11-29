package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * S2C notification identifying which Hive member opened the active shared storage container UI.
 */
public record HiveMindSharedStoragePayload(
    int containerId,
    @Nullable UUID openerUuid,
    String openerName,
    boolean active
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindSharedStoragePayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "shared_storage"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindSharedStoragePayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindSharedStoragePayload::write, HiveMindSharedStoragePayload::read);

    public static HiveMindSharedStoragePayload opened(int containerId, UUID openerUuid, String openerName) {
        return new HiveMindSharedStoragePayload(
            containerId,
            openerUuid,
            HiveMindStateSyncPayload.clip(openerName),
            true
        );
    }

    public static HiveMindSharedStoragePayload closed(int containerId) {
        return new HiveMindSharedStoragePayload(containerId, null, "", false);
    }

    private static HiveMindSharedStoragePayload read(FriendlyByteBuf in) {
        int containerId = in.readVarInt();
        boolean active = in.readBoolean();
        UUID openerUuid = in.readBoolean() ? in.readUUID() : null;
        String openerName = in.readUtf(HiveMindStateSyncPayload.MAX_TEXT_LENGTH);
        return new HiveMindSharedStoragePayload(containerId, openerUuid, openerName, active);
    }

    private void write(FriendlyByteBuf out) {
        out.writeVarInt(this.containerId);
        out.writeBoolean(this.active);
        out.writeBoolean(this.openerUuid != null);
        if (this.openerUuid != null) {
            out.writeUUID(this.openerUuid);
        }
        out.writeUtf(HiveMindStateSyncPayload.clip(this.openerName), HiveMindStateSyncPayload.MAX_TEXT_LENGTH);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindSharedStoragePayload> type() {
        return TYPE;
    }
}
