package net.iakee.hivemind.core;

import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.jspecify.annotations.Nullable;

public interface HiveEnderChestAccess {
    @Nullable EnderChestBlockEntity hivemind$getActiveChest();
}
