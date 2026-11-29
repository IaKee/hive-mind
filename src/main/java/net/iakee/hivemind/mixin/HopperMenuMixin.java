package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveStorageMenuAccess;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.HopperMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(HopperMenu.class)
public class HopperMenuMixin implements HiveStorageMenuAccess {
    @Shadow
    @Final
    private Container hopper;

    @Override
    public Container hivemind$getStorageContainer() {
        return this.hopper;
    }
}
