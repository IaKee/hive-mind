package net.iakee.hivemind.core;

import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

import java.util.AbstractList;
import java.util.function.Supplier;

/**
 * Routes hotbar slots (0..8) between the shared hive inventory and a player's personal hotbar
 * according to the hive's active {@link HiveSettings}, while keeping main inventory slots (9..35) always shared.
 */
public final class HiveRoutedNonNullList extends NonNullList<ItemStack> {
    private HiveRoutedNonNullList(RoutedDelegate delegate) {
        super(delegate, ItemStack.EMPTY);
    }

    public static HiveRoutedNonNullList create(
        NonNullList<ItemStack> hiveItems,
        NonNullList<ItemStack> personalHotbar,
        Supplier<HiveSettings> settingsSupplier
    ) {
        return new HiveRoutedNonNullList(new RoutedDelegate(hiveItems, personalHotbar, settingsSupplier));
    }

    private static final class RoutedDelegate extends AbstractList<ItemStack> {
        private final NonNullList<ItemStack> hiveItems;
        private final NonNullList<ItemStack> personalHotbar;
        private final Supplier<HiveSettings> settingsSupplier;

        private RoutedDelegate(
            NonNullList<ItemStack> hiveItems,
            NonNullList<ItemStack> personalHotbar,
            Supplier<HiveSettings> settingsSupplier
        ) {
            this.hiveItems = hiveItems;
            this.personalHotbar = personalHotbar;
            this.settingsSupplier = settingsSupplier;
        }

        private NonNullList<ItemStack> targetFor(int index) {
            if (index >= 0
                && index < PersonalInventoryState.HOTBAR_SIZE
                && !this.settingsSupplier.get().isHotbarSlotSynced(index)) {
                return this.personalHotbar;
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
