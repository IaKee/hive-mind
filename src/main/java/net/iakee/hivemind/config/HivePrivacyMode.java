package net.iakee.hivemind.config;

import com.mojang.serialization.Codec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/**
 * Join privacy mode for a managed Hive Mind group.
 */
public enum HivePrivacyMode {
    OPEN("open", "hivemind.privacy.open"),
    PASSWORD("password", "hivemind.privacy.password"),
    INVITE_ONLY("invite_only", "hivemind.privacy.invite_only");

    public static final Codec<HivePrivacyMode> CODEC = Codec.STRING.xmap(
        HivePrivacyMode::fromString,
        HivePrivacyMode::configValue
    );

    public static final StreamCodec<FriendlyByteBuf, HivePrivacyMode> STREAM_CODEC = StreamCodec.of(
        (buf, mode) -> buf.writeVarInt(mode.ordinal()),
        buf -> {
            int ordinal = buf.readVarInt();
            HivePrivacyMode[] values = values();
            return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : OPEN;
        }
    );

    private final String configValue;
    private final String translationKey;

    HivePrivacyMode(String configValue, String translationKey) {
        this.configValue = configValue;
        this.translationKey = translationKey;
    }

    public String configValue() {
        return this.configValue;
    }

    public String translationKey() {
        return this.translationKey;
    }

    public static HivePrivacyMode fromString(String raw) {
        if (raw == null) {
            return OPEN;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (HivePrivacyMode mode : values()) {
            if (mode.configValue.equals(normalized)) {
                return mode;
            }
        }
        return OPEN;
    }
}
