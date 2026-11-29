package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public interface HiveMultiPlayerGameModeAccess {
    void hivemind$setCarriedIndex(int slot);
}
