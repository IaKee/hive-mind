package net.iakee.hivemind.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public class ServerGamePacketListenerImplMixin {
    @Shadow
    public ServerPlayer player;

    @WrapOperation(
        method = "handlePlayerPositionChange",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSleeping()Z"
        )
    )
    private boolean hivemind$allowGroundSleeperMovement(ServerPlayer instance, Operation<Boolean> original) {
        if (((HiveLivingEntityAccess) instance).hivemind$isGroundSleeping()) {
            return false;
        }
        return original.call(instance);
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void hivemind$guardConcurrentContainerClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        if (HiveMindManager.shouldRejectStaleContainerClick(this.player, packet)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerClick", at = @At("RETURN"))
    private void hivemind$afterContainerClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        HiveMindManager.onAfterContainerClick(this.player);
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At("RETURN"))
    private void hivemind$afterCreativeSlot(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
        HiveMindManager.broadcastInventoryChanges(this.player);
    }

    @Inject(method = "handleAcceptPlayerLoad", at = @At("RETURN"))
    private void hivemind$afterPlayerLoaded(ServerboundPlayerLoadedPacket packet, CallbackInfo ci) {
        HiveMindManager.onPlayerLoaded(this.player);
    }

    @Inject(method = "handlePlayerAction", at = @At("RETURN"))
    private void hivemind$afterPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        ServerboundPlayerActionPacket.Action action = packet.getAction();
        if (action == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND
            || action == ServerboundPlayerActionPacket.Action.DROP_ITEM
            || action == ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS
            || action == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            HiveMindManager.broadcastInventoryChanges(this.player);
        }
    }
}
