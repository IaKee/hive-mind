package net.iakee.hivemind.core;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Per-player personal storage for inventory (0..35) and equipment slots when sync for those slots is disabled.
 */
public final class PersonalInventoryState {
    public static final int HOTBAR_SIZE = 9;
    public static final int INVENTORY_SIZE = Inventory.INVENTORY_SIZE;

    public static final Codec<PersonalInventoryState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        ItemStackWithSlot.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(PersonalInventoryState::encodeItems),
        ItemStackWithSlot.CODEC.listOf().optionalFieldOf("hotbar", List.of()).forGetter(ignored -> List.of()),
        Codec.unboundedMap(EquipmentSlot.CODEC, ItemStack.CODEC)
            .optionalFieldOf("equipment", Map.of())
            .forGetter(PersonalInventoryState::encodeEquipment),
        Codec.LONG.optionalFieldOf("last_active_epoch", 0L).forGetter(PersonalInventoryState::getLastActiveEpoch),
        Codec.LONG.optionalFieldOf("last_active_game_time", 0L).forGetter(PersonalInventoryState::getLastActiveGameTime)
    ).apply(instance, PersonalInventoryState::fromCodec));

    private final NonNullList<ItemStack> items = NonNullList.withSize(INVENTORY_SIZE, ItemStack.EMPTY);
    private final EnumMap<EquipmentSlot, ItemStack> equipmentMap = new EnumMap<>(EquipmentSlot.class);
    private long lastActiveEpoch;
    private long lastActiveGameTime;

    public PersonalInventoryState() {
    }

    private static PersonalInventoryState fromCodec(
        List<ItemStackWithSlot> items,
        List<ItemStackWithSlot> legacyHotbar,
        Map<EquipmentSlot, ItemStack> equipment,
        long lastActiveEpoch,
        long lastActiveGameTime
    ) {
        PersonalInventoryState state = new PersonalInventoryState();
        for (ItemStackWithSlot entry : legacyHotbar) {
            if (entry.isValidInContainer(HOTBAR_SIZE)) {
                state.items.set(entry.slot(), entry.stack().copy());
            }
        }
        for (ItemStackWithSlot entry : items) {
            if (entry.isValidInContainer(INVENTORY_SIZE)) {
                state.items.set(entry.slot(), entry.stack().copy());
            }
        }
        equipment.forEach((slot, stack) -> {
            if (slot != EquipmentSlot.MAINHAND && !stack.isEmpty()) {
                state.equipmentMap.put(slot, stack.copy());
            }
        });
        state.lastActiveEpoch = Math.max(0L, lastActiveEpoch);
        state.lastActiveGameTime = Math.max(0L, lastActiveGameTime);
        return state;
    }

    private List<ItemStackWithSlot> encodeItems() {
        List<ItemStackWithSlot> list = new ArrayList<>();
        for (int i = 0; i < INVENTORY_SIZE; i++) {
            ItemStack stack = this.items.get(i);
            if (!stack.isEmpty()) {
                list.add(new ItemStackWithSlot(i, stack.copy()));
            }
        }
        return list;
    }

    private Map<EquipmentSlot, ItemStack> encodeEquipment() {
        EnumMap<EquipmentSlot, ItemStack> copy = new EnumMap<>(EquipmentSlot.class);
        this.equipmentMap.forEach((slot, stack) -> {
            if (slot != EquipmentSlot.MAINHAND && !stack.isEmpty()) {
                copy.put(slot, stack.copy());
            }
        });
        return copy;
    }

    public NonNullList<ItemStack> getItems() {
        return this.items;
    }

    public NonNullList<ItemStack> getHotbarItems() {
        return this.items;
    }

    public EnumMap<EquipmentSlot, ItemStack> getEquipmentMap() {
        return this.equipmentMap;
    }

    public boolean isEmpty() {
        for (ItemStack stack : this.items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        for (ItemStack stack : this.equipmentMap.values()) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public long getLastActiveEpoch() {
        return this.lastActiveEpoch;
    }

    public void setLastActiveEpoch(long lastActiveEpoch) {
        this.lastActiveEpoch = Math.max(0L, lastActiveEpoch);
    }

    public long getLastActiveGameTime() {
        return this.lastActiveGameTime;
    }

    public void setLastActiveGameTime(long lastActiveGameTime) {
        this.lastActiveGameTime = Math.max(0L, lastActiveGameTime);
    }

    public void touchActivity(long epochSeconds, long gameTime) {
        this.lastActiveEpoch = Math.max(0L, epochSeconds);
        this.lastActiveGameTime = Math.max(0L, gameTime);
    }
}
