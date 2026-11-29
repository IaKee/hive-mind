package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public class PlayerListMixin {
    @Inject(method = "sendPlayerPermissionLevel(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("RETURN"))
    private void hivemind$afterSendPlayerPermissionLevel(ServerPlayer player, CallbackInfo ci) {
        HiveMindManager.onPlayerPermissionsChanged(player);
    }
}
