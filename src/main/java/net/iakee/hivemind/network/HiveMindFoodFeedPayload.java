package net.iakee.hivemind.network;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Notifies group clients when a member consumes food so it can appear in the HUD hunger feed.
 */
public record HiveMindFoodFeedPayload(
    String playerName,
    ItemStack foodItem,
    int recoveredFoodPoints
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HiveMindFoodFeedPayload> TYPE =
        new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "food_feed"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HiveMindFoodFeedPayload> STREAM_CODEC =
        StreamCodec.ofMember(HiveMindFoodFeedPayload::write, HiveMindFoodFeedPayload::read);

    private static HiveMindFoodFeedPayload read(RegistryFriendlyByteBuf input) {
        String playerName = input.readUtf(64);
        ItemStack stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(input);
        int recovered = Math.max(0, input.readVarInt());
        return new HiveMindFoodFeedPayload(playerName, stack, recovered);
    }

    private void write(RegistryFriendlyByteBuf output) {
        output.writeUtf(this.playerName != null ? this.playerName : "", 64);
        ItemStack safeStack = this.foodItem != null ? this.foodItem : ItemStack.EMPTY;
        ItemStack.OPTIONAL_STREAM_CODEC.encode(output, safeStack);
        output.writeVarInt(Math.max(0, this.recoveredFoodPoints));
    }

    @Override
    public CustomPacketPayload.Type<HiveMindFoodFeedPayload> type() {
        return TYPE;
    }
}
