package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveContainerMenuAccess;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin implements HiveContainerMenuAccess {
    @Shadow
    protected abstract void resetQuickCraft();

    @Override
    public void hivemind$resetQuickCraft() {
        this.resetQuickCraft();
    }
}
