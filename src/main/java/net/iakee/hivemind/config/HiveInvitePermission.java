package net.iakee.hivemind.config;

import com.mojang.serialization.Codec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Controls who inside a Hive is allowed to accept join requests and send invitations.
 */
public enum HiveInvitePermission {
    ANY_MEMBER("any_member", "hivemind.settings.invite_permission.any_member"),
    LEADER_ONLY("leader_only", "hivemind.settings.invite_permission.leader_only"),
    ADMIN_ONLY("admin_only", "hivemind.settings.invite_permission.admin_only");

    public static final Codec<HiveInvitePermission> CODEC = Codec.STRING.xmap(
        HiveInvitePermission::fromString,
        HiveInvitePermission::configValue
    );

    public static final StreamCodec<FriendlyByteBuf, HiveInvitePermission> STREAM_CODEC = StreamCodec.of(
        (buf, mode) -> buf.writeVarInt(mode.ordinal()),
        buf -> {
            int ordinal = buf.readVarInt();
            HiveInvitePermission[] values = values();
            return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : ANY_MEMBER;
        }
    );

    private final String configValue;
    private final String translationKey;

    HiveInvitePermission(String configValue, String translationKey) {
        this.configValue = configValue;
        this.translationKey = translationKey;
    }

    public String configValue() {
        return this.configValue;
    }

    public String translationKey() {
        return this.translationKey;
    }

    public static HiveInvitePermission fromString(@Nullable String raw) {
        if (raw == null) {
            return ANY_MEMBER;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (HiveInvitePermission mode : values()) {
            if (mode.configValue.equals(normalized)) {
                return mode;
            }
        }
        return ANY_MEMBER;
    }

    public static HiveInvitePermission parseConfigValue(@Nullable String raw) {
        if (raw == null) {
            return ANY_MEMBER;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (HiveInvitePermission mode : values()) {
            if (mode.configValue.equals(normalized)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Invalid " + HiveMindConfig.KEY_INVITE_PERMISSION + ": " + raw);
    }
}
