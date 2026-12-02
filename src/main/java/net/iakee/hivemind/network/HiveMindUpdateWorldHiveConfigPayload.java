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
    boolean allowNoHive,
    boolean showKofiButton,
    int changedFields
) implements CustomPacketPayload {
    public static final int VISITOR_TUTORIAL_TOASTS = 1;
    public static final int DEFAULT_HIVE_NAME = 1 << 1;
    public static final int DEFAULT_HIVE_JOIN_MODE = 1 << 2;
    public static final int DEFAULT_HIVE_MEMBERS = 1 << 3;
    public static final int ALLOW_NO_HIVE = 1 << 4;
    public static final int SHOW_KOFI_BUTTON = 1 << 5;
    public static final int ALL_FIELDS = (1 << 6) - 1;

    public HiveMindUpdateWorldHiveConfigPayload(
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton
    ) {
        this(
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            showKofiButton,
            ALL_FIELDS
        );
    }

    public HiveMindUpdateWorldHiveConfigPayload(
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive
    ) {
        this(visitorTutorialToasts, defaultHiveName, defaultHiveJoinMode, defaultHiveMembers, allowNoHive, true, ALL_FIELDS);
    }

    public static final CustomPacketPayload.Type<HiveMindUpdateWorldHiveConfigPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "update_world_hive_config"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindUpdateWorldHiveConfigPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindUpdateWorldHiveConfigPayload::write, HiveMindUpdateWorldHiveConfigPayload::read);

    public HiveMindUpdateWorldHiveConfigPayload {
        defaultHiveName = HiveMindConfig.sanitizeDefaultHiveName(defaultHiveName);
        defaultHiveJoinMode = defaultHiveJoinMode != null ? defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE;
        defaultHiveMembers = HiveMindConfig.sanitizeDefaultHiveMembers(defaultHiveMembers);
        changedFields &= ALL_FIELDS;
    }

    public boolean changes(int field) {
        return (this.changedFields & field) != 0;
    }

    private static HiveMindUpdateWorldHiveConfigPayload read(FriendlyByteBuf in) {
        return new HiveMindUpdateWorldHiveConfigPayload(
            in.readVarInt(),
            in.readBoolean(),
            in.readUtf(HiveMindConfig.MAX_DEFAULT_HIVE_NAME_LENGTH),
            DefaultHiveJoinMode.STREAM_CODEC.decode(in),
            in.readUtf(512),
            in.readBoolean(),
            in.readBoolean()
        );
    }

    private HiveMindUpdateWorldHiveConfigPayload(
        int changedFields,
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton
    ) {
        this(
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            showKofiButton,
            changedFields
        );
    }

    private void write(FriendlyByteBuf out) {
        out.writeVarInt(this.changedFields & ALL_FIELDS);
        out.writeBoolean(this.visitorTutorialToasts);
        out.writeUtf(HiveMindConfig.sanitizeDefaultHiveName(this.defaultHiveName), HiveMindConfig.MAX_DEFAULT_HIVE_NAME_LENGTH);
        DefaultHiveJoinMode.STREAM_CODEC.encode(
            out,
            this.defaultHiveJoinMode != null ? this.defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE
        );
        out.writeUtf(HiveMindConfig.sanitizeDefaultHiveMembers(this.defaultHiveMembers), 512);
        out.writeBoolean(this.allowNoHive);
        out.writeBoolean(this.showKofiButton);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindUpdateWorldHiveConfigPayload> type() {
        return TYPE;
    }
}
