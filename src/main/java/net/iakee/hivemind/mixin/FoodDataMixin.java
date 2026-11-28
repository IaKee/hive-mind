package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveFoodDataFieldsAccess;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FoodData.class)
public interface FoodDataMixin extends HiveFoodDataFieldsAccess {
    @Override
    @Accessor("exhaustionLevel")
    float hivemind$getExhaustionLevel();

    @Override
    @Accessor("exhaustionLevel")
    void hivemind$setExhaustionLevel(float exhaustionLevel);

    @Override
    @Accessor("tickTimer")
    int hivemind$getTickTimer();

    @Override
    @Accessor("tickTimer")
    void hivemind$setTickTimer(int tickTimer);
}
