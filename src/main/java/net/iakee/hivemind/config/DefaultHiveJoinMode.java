package net.iakee.hivemind.config;

import com.mojang.serialization.Codec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Controls which players are automatically placed in the world's default Hive when joining.
 */
public enum DefaultHiveJoinMode {
    EVERYONE("everyone", "hivemind.settings.default_hive_join.everyone"),
    SELECTED("selected", "hivemind.settings.default_hive_join.selected"),
    NOBODY("nobody", "hivemind.settings.default_hive_join.nobody");

    public static final Codec<DefaultHiveJoinMode> CODEC = Codec.STRING.xmap(
        DefaultHiveJoinMode::fromString,
        DefaultHiveJoinMode::configValue
    );

    public static final StreamCodec<FriendlyByteBuf, DefaultHiveJoinMode> STREAM_CODEC = StreamCodec.of(
        (buf, mode) -> buf.writeVarInt(mode.ordinal()),
        buf -> {
            int ordinal = buf.readVarInt();
            DefaultHiveJoinMode[] values = values();
            return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : EVERYONE;
        }
    );

    private final String configValue;
    private final String translationKey;

    DefaultHiveJoinMode(String configValue, String translationKey) {
        this.configValue = configValue;
        this.translationKey = translationKey;
    }

    public String configValue() {
        return this.configValue;
    }

    public String translationKey() {
        return this.translationKey;
    }

    public static DefaultHiveJoinMode fromString(@Nullable String raw) {
        if (raw == null) {
            return EVERYONE;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (DefaultHiveJoinMode mode : values()) {
            if (mode.configValue.equals(normalized)) {
                return mode;
            }
        }
        return EVERYONE;
    }

    public static DefaultHiveJoinMode parseConfigValue(@Nullable String raw) {
        if (raw == null) {
            return EVERYONE;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (DefaultHiveJoinMode mode : values()) {
            if (mode.configValue.equals(normalized)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Invalid " + HiveMindConfig.KEY_DEFAULT_HIVE_JOIN_MODE + ": " + raw);
    }
}
