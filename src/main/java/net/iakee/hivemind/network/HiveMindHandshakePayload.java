package net.iakee.hivemind.network;

import net.fabricmc.loader.api.FabricLoader;
import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ConfigurationTask;
import org.jspecify.annotations.Nullable;

/**
 * Configuration-phase version handshake exchanged before entering {@code PLAY} so mismatched
 * protocol versions or unmodded clients disconnect with a clear message instead of failing on
 * play-phase payload decoding.
 */
public record HiveMindHandshakePayload(
    int protocolVersion,
    String modVersion
) implements CustomPacketPayload {
    public static final int PROTOCOL_VERSION = 1;
    private static final int MAX_MOD_VERSION_LENGTH = 64;

    public static final CustomPacketPayload.Type<HiveMindHandshakePayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "handshake"));

    public static final ConfigurationTask.Type TASK_TYPE =
        new ConfigurationTask.Type(HiveMindMod.MOD_ID + ":handshake");

    public static final StreamCodec<FriendlyByteBuf, HiveMindHandshakePayload> STREAM_CODEC = StreamCodec.of(
        (buf, payload) -> {
            buf.writeVarInt(payload.protocolVersion);
            buf.writeUtf(sanitizeVersion(payload.modVersion), MAX_MOD_VERSION_LENGTH);
        },
        buf -> new HiveMindHandshakePayload(
            buf.readVarInt(),
            sanitizeVersion(buf.readUtf(MAX_MOD_VERSION_LENGTH))
        )
    );

    public HiveMindHandshakePayload {
        modVersion = sanitizeVersion(modVersion);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static String currentModVersion() {
        return FabricLoader.getInstance()
            .getModContainer(HiveMindMod.MOD_ID)
            .map(container -> sanitizeVersion(container.getMetadata().getVersion().getFriendlyString()))
            .orElse("unknown");
    }

    public static HandshakeDecision evaluateClientHandshake(
        int serverProtocol,
        String serverModVersion,
        boolean clientHasChannel,
        @Nullable HiveMindHandshakePayload clientResponse
    ) {
        String cleanServerVersion = sanitizeVersion(serverModVersion);
        if (!clientHasChannel || clientResponse == null) {
            return HandshakeDecision.reject(
                "This server requires Hive Mind " + cleanServerVersion + " (protocol " + serverProtocol + ")."
            );
        }
        String cleanClientVersion = sanitizeVersion(clientResponse.modVersion());
        if (clientResponse.protocolVersion() != serverProtocol) {
            return HandshakeDecision.reject(
                "Hive Mind protocol mismatch: server uses " + cleanServerVersion + " (protocol " + serverProtocol
                    + "), client uses " + cleanClientVersion + " (protocol " + clientResponse.protocolVersion() + ")."
            );
        }
        return HandshakeDecision.accept(!cleanServerVersion.equals(cleanClientVersion));
    }

    private static String sanitizeVersion(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        String trimmed = raw.trim();
        return trimmed.length() > MAX_MOD_VERSION_LENGTH
            ? trimmed.substring(0, MAX_MOD_VERSION_LENGTH)
            : trimmed;
    }

    public record HandshakeDecision(boolean accepted, @Nullable String disconnectReason, boolean modVersionDiffers) {
        public static HandshakeDecision accept(boolean modVersionDiffers) {
            return new HandshakeDecision(true, null, modVersionDiffers);
        }

        public static HandshakeDecision reject(String disconnectReason) {
            return new HandshakeDecision(false, disconnectReason, true);
        }
    }
}
