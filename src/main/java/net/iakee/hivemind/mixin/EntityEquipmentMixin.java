package net.iakee.hivemind.mixin;

import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveEquipmentAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.PlayerEquipment;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.EnumMap;
import java.util.Objects;
import java.util.function.Supplier;

@Mixin(EntityEquipment.class)
public class EntityEquipmentMixin implements HiveEquipmentAccess {
    @Mutable
    @Shadow
    @Final
    private EnumMap<EquipmentSlot, ItemStack> items;

    @Unique
    private @Nullable EnumMap<EquipmentSlot, ItemStack> hivemind$hiveItems;

    @Unique
    private @Nullable EnumMap<EquipmentSlot, ItemStack> hivemind$personalItems;

    @Unique
    private @Nullable Supplier<HiveSettings> hivemind$settingsSupplier;

    @Override
    public EnumMap<EquipmentSlot, ItemStack> hivemind$getEquipmentItems() {
        return this.items;
    }

    @Override
    public void hivemind$setEquipmentItems(EnumMap<EquipmentSlot, ItemStack> items) {
        this.items = items;
    }

    @Override
    public void hivemind$setRoutedMaps(
        @Nullable EnumMap<EquipmentSlot, ItemStack> hiveItems,
        @Nullable EnumMap<EquipmentSlot, ItemStack> personalItems,
        @Nullable Supplier<HiveSettings> settingsSupplier
    ) {
        this.hivemind$hiveItems = hiveItems;
        this.hivemind$personalItems = personalItems;
        this.hivemind$settingsSupplier = settingsSupplier;
    }

    @Unique
    private boolean hivemind$isRouted() {
        return this.hivemind$hiveItems != null && this.hivemind$personalItems != null && this.hivemind$settingsSupplier != null;
    }

    @Unique
    private boolean hivemind$isPlayerEquipment() {
        return (Object) this instanceof PlayerEquipment;
    }

    @Unique
    private boolean hivemind$isSkippedSlot(EquipmentSlot slot) {
        return slot == EquipmentSlot.MAINHAND && hivemind$isPlayerEquipment();
    }

    @Unique
    private EnumMap<EquipmentSlot, ItemStack> hivemind$mapFor(EquipmentSlot slot) {
        return this.hivemind$settingsSupplier.get().isEquipmentSlotSynced(slot)
            ? this.hivemind$hiveItems
            : this.hivemind$personalItems;
    }

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedGet(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
        if (hivemind$isRouted() && !hivemind$isSkippedSlot(slot)) {
            cir.setReturnValue(hivemind$mapFor(slot).getOrDefault(slot, ItemStack.EMPTY));
        }
    }

    @Inject(method = "set", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedSet(EquipmentSlot slot, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) {
        if (hivemind$isRouted() && !hivemind$isSkippedSlot(slot)) {
            ItemStack prev = hivemind$mapFor(slot).put(slot, stack);
            cir.setReturnValue(Objects.requireNonNullElse(prev, ItemStack.EMPTY));
        }
    }

    @Inject(method = "isEmpty", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedIsEmpty(CallbackInfoReturnable<Boolean> cir) {
        if (hivemind$isRouted()) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (hivemind$isSkippedSlot(slot)) {
                    continue;
                }
                if (!hivemind$mapFor(slot).getOrDefault(slot, ItemStack.EMPTY).isEmpty()) {
                    cir.setReturnValue(false);
                    return;
                }
            }
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedTick(Entity entity, CallbackInfo ci) {
        if (hivemind$isRouted()) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (hivemind$isSkippedSlot(slot)) {
                    continue;
                }
                ItemStack stack = hivemind$mapFor(slot).getOrDefault(slot, ItemStack.EMPTY);
                if (!stack.isEmpty()) {
                    stack.inventoryTick(entity.level(), entity, slot);
                }
            }
            ci.cancel();
        }
    }

    @Inject(method = "setAll", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedSetAll(EntityEquipment other, CallbackInfo ci) {
        if (hivemind$isRouted()) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (hivemind$isSkippedSlot(slot)) {
                    continue;
                }
                ItemStack stack = other.get(slot);
                hivemind$mapFor(slot).put(slot, stack);
            }
            ci.cancel();
        }
    }

    @Inject(method = "dropAll", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedDropAll(LivingEntity entity, CallbackInfo ci) {
        if (hivemind$isRouted()) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (hivemind$isSkippedSlot(slot)) {
                    continue;
                }
                EnumMap<EquipmentSlot, ItemStack> map = hivemind$mapFor(slot);
                ItemStack stack = map.getOrDefault(slot, ItemStack.EMPTY);
                if (!stack.isEmpty()) {
                    ItemEntity drop = entity.createItemStackToDrop(stack, true, false);
                    if (drop != null) {
                        entity.level().addFreshEntity(drop);
                    }
                    map.put(slot, ItemStack.EMPTY);
                }
            }
            ci.cancel();
        }
    }

    @Inject(method = "clear", at = @At("HEAD"), cancellable = true)
    private void hivemind$routedClear(CallbackInfo ci) {
        if (hivemind$isRouted()) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (hivemind$isSkippedSlot(slot)) {
                    continue;
                }
                hivemind$mapFor(slot).put(slot, ItemStack.EMPTY);
            }
            ci.cancel();
        }
    }
}
