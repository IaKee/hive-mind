package net.iakee.hivemind.core;

import net.minecraft.world.entity.PortalProcessor;
import org.jspecify.annotations.Nullable;

public interface HiveEntityPortalAccess {
    @Nullable PortalProcessor hivemind$getPortalProcess();

    void hivemind$setPortalProcess(@Nullable PortalProcessor portalProcess);
}
