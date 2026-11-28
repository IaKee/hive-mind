package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Syncs the server's active Hive Mind bond percentages (hunger, effects, damage) to modded clients.
 */
public record HiveMindBondSyncPayload(int hungerPercent, int effectsPercent, int damagePercent) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindBondSyncPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "bond_sync"));

    public static final StreamCodec<FriendlyByteBuf, HiveMindBondSyncPayload> STREAM_CODEC =
        CustomPacketPayload.codec(HiveMindBondSyncPayload::write, HiveMindBondSyncPayload::new);

    private HiveMindBondSyncPayload(FriendlyByteBuf input) {
        this(
            Math.max(0, input.readVarInt()),
            Math.max(0, input.readVarInt()),
            Math.max(0, input.readVarInt())
        );
    }

    private void write(FriendlyByteBuf output) {
        output.writeVarInt(Math.max(0, this.hungerPercent));
        output.writeVarInt(Math.max(0, this.effectsPercent));
        output.writeVarInt(Math.max(0, this.damagePercent));
    }

    public static HiveMindBondSyncPayload fromSettings(HiveSettings settings) {
        HiveSettings safe = settings != null ? settings : HiveSettings.defaults();
        int hunger = Math.max(0, Math.round(safe.hungerWeight() * 100.0F));
        int affinity = Math.max(HiveMindConfig.MIN_AFFINITY, Math.min(HiveMindConfig.MAX_AFFINITY, safe.affinity()));
        int effects = safe.syncEffects() ? affinity : 0;
        return new HiveMindBondSyncPayload(hunger, effects, affinity);
    }

    public static HiveMindBondSyncPayload fromConfig() {
        return fromSettings(HiveMindConfig.toHiveSettings());
    }

    @Override
    public CustomPacketPayload.Type<HiveMindBondSyncPayload> type() {
        return TYPE;
    }
}
