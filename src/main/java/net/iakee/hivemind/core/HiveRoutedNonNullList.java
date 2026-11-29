package net.iakee.hivemind.core;

import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

import java.util.AbstractList;
import java.util.function.Supplier;

/**
 * Routes inventory slots (0..35) between the shared hive inventory and a player's personal inventory
 * according to the hive's active {@link HiveSettings}.
 */
public final class HiveRoutedNonNullList extends NonNullList<ItemStack> {
    private HiveRoutedNonNullList(RoutedDelegate delegate) {
        super(delegate, ItemStack.EMPTY);
    }

    public static HiveRoutedNonNullList create(
        NonNullList<ItemStack> hiveItems,
        NonNullList<ItemStack> personalItems,
        Supplier<HiveSettings> settingsSupplier
    ) {
        return new HiveRoutedNonNullList(new RoutedDelegate(hiveItems, personalItems, settingsSupplier));
    }

    private static final class RoutedDelegate extends AbstractList<ItemStack> {
        private final NonNullList<ItemStack> hiveItems;
        private final NonNullList<ItemStack> personalItems;
        private final Supplier<HiveSettings> settingsSupplier;

        private RoutedDelegate(
            NonNullList<ItemStack> hiveItems,
            NonNullList<ItemStack> personalItems,
            Supplier<HiveSettings> settingsSupplier
        ) {
            this.hiveItems = hiveItems;
            this.personalItems = personalItems;
            this.settingsSupplier = settingsSupplier;
        }

        private NonNullList<ItemStack> targetFor(int index) {
            if (index >= 0
                && index < this.personalItems.size()
                && !this.settingsSupplier.get().isInventorySlotSynced(index)) {
                return this.personalItems;
            }
            return this.hiveItems;
        }

        @Override
        public ItemStack get(int index) {
            return targetFor(index).get(index);
        }

        @Override
        public ItemStack set(int index, ItemStack element) {
            return targetFor(index).set(index, element);
        }

        @Override
        public int size() {
            return this.hiveItems.size();
        }
    }
}
