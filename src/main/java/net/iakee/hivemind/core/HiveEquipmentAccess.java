package net.iakee.hivemind.core;

import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.function.Supplier;

public interface HiveEquipmentAccess {
    EnumMap<EquipmentSlot, ItemStack> hivemind$getEquipmentItems();

    void hivemind$setEquipmentItems(EnumMap<EquipmentSlot, ItemStack> items);

    void hivemind$setRoutedMaps(
        @Nullable EnumMap<EquipmentSlot, ItemStack> hiveItems,
        @Nullable EnumMap<EquipmentSlot, ItemStack> personalItems,
        @Nullable Supplier<HiveSettings> settingsSupplier
    );
}
