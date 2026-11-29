package net.iakee.hivemind.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.HiveMultiPlayerGameModeAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Environment(EnvType.CLIENT)
@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Inject(method = "handleSetHeldSlot", at = @At("RETURN"))
    private void hivemind$syncCarriedIndexOnServerSlotUpdate(ClientboundSetHeldSlotPacket packet, CallbackInfo ci) {
        if (!Inventory.isHotbarSlot(packet.slot())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode != null) {
            // Keep carriedIndex aligned with server-pushed slot changes so the next client tick
            // does not echo a stale ServerboundSetCarriedItemPacket back to the hive.
            ((HiveMultiPlayerGameModeAccess) minecraft.gameMode).hivemind$setCarriedIndex(packet.slot());
        }
    }
}
