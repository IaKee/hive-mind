package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HivePortalProcessorAccess;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.level.block.Portal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PortalProcessor.class)
public interface PortalProcessorMixin extends HivePortalProcessorAccess {
    @Override
    @Accessor("portal")
    Portal hivemind$getPortal();
}
