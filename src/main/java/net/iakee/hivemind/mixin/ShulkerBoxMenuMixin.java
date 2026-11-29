package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveStorageMenuAccess;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ShulkerBoxMenu.class)
public class ShulkerBoxMenuMixin implements HiveStorageMenuAccess {
    @Shadow
    @Final
    private Container container;

    @Override
    public Container hivemind$getStorageContainer() {
        return this.container;
    }
}
