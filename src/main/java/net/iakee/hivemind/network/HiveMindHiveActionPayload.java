package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * C2S membership/leader actions on a Hive (leave, respond to invite, invite, kick, promote, disband).
 */
public record HiveMindHiveActionPayload(
    Action action,
    @Nullable UUID targetUuid,
    String targetHiveId
) implements CustomPacketPayload {
    public enum Action {
        LEAVE,
        ACCEPT_INVITE,
        DECLINE_INVITE,
        INVITE_PLAYER,
        KICK_MEMBER,
        PROMOTE_LEADER,
        DISBAND,
        REQUEST_JOIN,
        APPROVE_JOIN_REQUEST,
        DENY_JOIN_REQUEST
    }

    public static final CustomPacketPayload.Type<HiveMindHiveActionPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "hive_action"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindHiveActionPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindHiveActionPayload::write, HiveMindHiveActionPayload::new);

    private HiveMindHiveActionPayload(FriendlyByteBuf in) {
        this(
            in.readEnum(Action.class),
            in.readBoolean() ? in.readUUID() : null,
            in.readUtf(64)
        );
    }

    private void write(FriendlyByteBuf out) {
        out.writeEnum(this.action != null ? this.action : Action.LEAVE);
        out.writeBoolean(this.targetUuid != null);
        if (this.targetUuid != null) {
            out.writeUUID(this.targetUuid);
        }
        out.writeUtf(this.targetHiveId != null ? this.targetHiveId : "", 64);
    }

    @Override
    public CustomPacketPayload.Type<HiveMindHiveActionPayload> type() {
        return TYPE;
    }
}
