package net.iakee.hivemind.core;

import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;

import java.util.stream.Stream;

public interface HiveFoxAccess {
    Stream<EntityReference<LivingEntity>> hivemind$getTrustedEntities();

    void hivemind$addTrustedEntity(LivingEntity entity);
}
