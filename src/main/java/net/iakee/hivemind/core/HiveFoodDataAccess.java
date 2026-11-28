package net.iakee.hivemind.core;

import net.minecraft.world.food.FoodData;

public interface HiveFoodDataAccess {
    void hivemind$setFoodData(FoodData foodData);

    FoodData hivemind$getFoodData();
}
