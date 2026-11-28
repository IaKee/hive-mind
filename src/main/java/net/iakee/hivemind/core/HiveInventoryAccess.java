package net.iakee.hivemind.core;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

public interface HiveInventoryAccess {
    NonNullList<ItemStack> hivemind$getItems();

    void hivemind$setItems(NonNullList<ItemStack> items);
}
