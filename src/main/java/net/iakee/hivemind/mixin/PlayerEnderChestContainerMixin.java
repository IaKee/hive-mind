package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveEnderChestAccess;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(PlayerEnderChestContainer.class)
public class PlayerEnderChestContainerMixin implements HiveEnderChestAccess {
    // The active block entity is private in vanilla; exposing it prevents shared access from leaving stale viewers.
    @Shadow
    private @Nullable EnderChestBlockEntity activeChest;

    @Override
    public @Nullable EnderChestBlockEntity hivemind$getActiveChest() {
        return this.activeChest;
    }
}
