package net.iakee.hivemind.core;

import net.minecraft.core.Direction;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityEquipment;
import org.jspecify.annotations.Nullable;

public interface HiveLivingEntityAccess {
    EntityEquipment hivemind$getEquipment();

    void hivemind$detectEquipmentUpdates();

    int hivemind$decreaseAirSupply(int currentSupply);

    boolean hivemind$checkTotemDeathProtection(DamageSource source);

    void hivemind$setGroundSleeping(boolean groundSleeping, @Nullable Direction orientation);

    boolean hivemind$isGroundSleeping();

    @Nullable Direction hivemind$getGroundSleepOrientation();
}
