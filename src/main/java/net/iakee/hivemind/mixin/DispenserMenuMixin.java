package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveStorageMenuAccess;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.DispenserMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(DispenserMenu.class)
public class DispenserMenuMixin implements HiveStorageMenuAccess {
    @Shadow
    @Final
    private Container dispenser;

    @Override
    public Container hivemind$getStorageContainer() {
        return this.dispenser;
    }
}
