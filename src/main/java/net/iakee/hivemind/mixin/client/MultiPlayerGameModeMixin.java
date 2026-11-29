package net.iakee.hivemind.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.client.HiveMultiPlayerGameModeAccess;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Environment(EnvType.CLIENT)
@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin implements HiveMultiPlayerGameModeAccess {
    @Shadow
    private int carriedIndex;

    @Override
    public void hivemind$setCarriedIndex(int slot) {
        this.carriedIndex = slot;
    }
}
