package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveMindConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S request from a Server Host/OP to update server-wide default world hive and onboarding config.
 */
public record HiveMindUpdateWorldHiveConfigPayload(
    boolean visitorTutorialToasts,
    String defaultHiveName,
    DefaultHiveJoinMode defaultHiveJoinMode,
    String defaultHiveMembers,
    boolean allowNoHive
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindUpdateWorldHiveConfigPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "update_world_hive_config"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUpdateWorldHiveConfigPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUpdateWorldHiveConfigPayload::write, HiveMindUpdateWorldHiveConfigPayload::read);

    public HiveMindUpdateWorldHiveConfigPayload {
        defaultHiveName = HiveMindConfig.sanitizeDefaultHiveName(defaultHiveName);
        defaultHiveJoinMode = defaultHiveJoinMode != null ? defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE;
        defaultHiveMembers = HiveMindConfig.sanitizeDefaultHiveMembers(defaultHiveMembers);
    }

    private static HiveMindUpdateWorldHiveConfigPayload read(FriendlyByteBuf in) {
        return new HiveMindUpdateWorldHiveConfigPayload(
            in.readBoolean(),
            in.readUtf(HiveMindConfig.MAX_DEFAULT_HIVE_NAME_LENGTH),
            DefaultHiveJoinMode.STREAM_CODEC.decode(in),
            in.readUtf(512),
            in.readBoolean()
        );
    }

    private void write(FriendlyByteBuf out) {
        out.writeBoolean(this.visitorTutorialToasts);
        out.writeUtf(HiveMindConfig.sanitizeDefaultHiveName(this.defaultHiveName), HiveMindConfig.MAX_DEFAULT_HIVE_NAME_LENGTH);
        DefaultHiveJoinMode.STREAM_CODEC.encode(
            out,
            this.defaultHiveJoinMode != null ? this.defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE
        );
        out.writeUtf(HiveMindConfig.sanitizeDefaultHiveMembers(this.defaultHiveMembers), 512);
        out.writeBoolean(this.allowNoHive);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUpdateWorldHiveConfigPayload> type() {
        return TYPE;
    }
}
