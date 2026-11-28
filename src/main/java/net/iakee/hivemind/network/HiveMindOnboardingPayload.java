package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveMindConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Sent to joining players when visitor onboarding tutorial toasts are enabled on the host/server.
 */
public record HiveMindOnboardingPayload(
    String hiveName,
    int otherMemberCount,
    int affinityPercent,
    boolean syncHotbar,
    boolean syncEffects,
    boolean syncAdvancements,
    boolean comunism,
    boolean sharedPortals,
    boolean includeCommandsGuide
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindOnboardingPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "onboarding_toasts"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindOnboardingPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindOnboardingPayload::write, HiveMindOnboardingPayload::new);

    private HiveMindOnboardingPayload(FriendlyByteBuf input) {
        this(
            input.readUtf(128),
            Math.max(0, input.readVarInt()),
            Math.max(HiveMindConfig.MIN_AFFINITY, Math.min(HiveMindConfig.MAX_AFFINITY, input.readVarInt())),
            input.readBoolean(),
            input.readBoolean(),
            input.readBoolean(),
            input.readBoolean(),
            input.readBoolean(),
            input.readBoolean()
        );
    }

    private void write(FriendlyByteBuf output) {
        output.writeUtf(this.hiveName != null ? this.hiveName : "", 128);
        output.writeVarInt(Math.max(0, this.otherMemberCount));
        output.writeVarInt(Math.max(HiveMindConfig.MIN_AFFINITY, Math.min(HiveMindConfig.MAX_AFFINITY, this.affinityPercent)));
        output.writeBoolean(this.syncHotbar);
        output.writeBoolean(this.syncEffects);
        output.writeBoolean(this.syncAdvancements);
        output.writeBoolean(this.comunism);
        output.writeBoolean(this.sharedPortals);
        output.writeBoolean(this.includeCommandsGuide);
    }

    public static HiveMindOnboardingPayload fromSettings(
        String hiveName,
        int otherMemberCount,
        boolean includeCommandsGuide,
        net.iakee.hivemind.config.HiveSettings settings
    ) {
        net.iakee.hivemind.config.HiveSettings safe = settings != null
            ? settings
            : net.iakee.hivemind.config.HiveSettings.defaults();
        return new HiveMindOnboardingPayload(
            hiveName,
            Math.max(0, otherMemberCount),
            safe.affinity(),
            safe.syncHotbar(),
            safe.syncEffects(),
            safe.syncAdvancements(),
            safe.comunism(),
            safe.sharedPortals(),
            includeCommandsGuide
        );
    }

    public static HiveMindOnboardingPayload fromConfig(
        String hiveName,
        int otherMemberCount,
        boolean includeCommandsGuide
    ) {
        return fromSettings(
            hiveName,
            otherMemberCount,
            includeCommandsGuide,
            HiveMindConfig.toHiveSettings()
        );
    }

    @Override
    public CustomPacketPayload.Type<HiveMindOnboardingPayload> type() {
        return TYPE;
    }
}
