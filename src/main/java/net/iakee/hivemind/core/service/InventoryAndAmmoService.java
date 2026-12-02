package net.iakee.hivemind.core.service;

import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveServerPlayerGameModeAccess;
import net.iakee.hivemind.core.PersonalInventoryState;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Handles shared inventory broadcasting, runtime slot-sync transition drops,
 * authoritative ammo reservation, and outbound held-item packet masking/deferral.
 */
public final class InventoryAndAmmoService {
    private final HiveMindContexts.InventoryAmmo ctx;

    public InventoryAndAmmoService(HiveMindContexts.InventoryAmmo ctx) {
        this.ctx = ctx;
    }

    public void prepareSlotSyncTransition(
        @Nullable ServerPlayer initiator,
        HiveMindConfig.SlotSyncState prevState,
        HiveMindConfig.SlotSyncState nextState
    ) {
        if (prevState.equals(nextState)) {
            return;
        }
        HiveMindData data = this.ctx.data();
        for (HiveMind hive : data.getAll()) {
            if (hive.isCustomSettings()) {
                continue;
            }
            prepareSlotSyncTransitionForHive(hive, initiator, hive.getLastAppliedSlotSync(), nextState);
        }
        this.ctx.setLastAppliedSlotSync(nextState);
    }

    public void prepareSlotSyncTransitionForHive(
        HiveMind hive,
        @Nullable ServerPlayer initiator,
        HiveMindConfig.SlotSyncState prevState,
        HiveMindConfig.SlotSyncState nextState
    ) {
        if (prevState.equals(nextState)) {
            return;
        }

        String hiveId = hive.getId();
        for (ServerPlayer player : this.ctx.getOnlineMembers(hiveId)) {
            if (player.isUsingItem()) {
                InteractionHand usedHand = player.getUsedItemHand();
                boolean handSyncChanged;
                if (usedHand == InteractionHand.MAIN_HAND) {
                    int selectedSlot = player.getInventory().getSelectedSlot();
                    handSyncChanged = prevState.isHotbarSlotSynced(selectedSlot) != nextState.isHotbarSlotSynced(selectedSlot);
                } else {
                    handSyncChanged = prevState.isEquipmentSlotSynced(EquipmentSlot.OFFHAND) != nextState.isEquipmentSlotSynced(EquipmentSlot.OFFHAND);
                }
                if (handSyncChanged) {
                    player.stopUsingItem();
                }
            }
            this.ctx.deferredHeldItemSyncs().remove(player.getUUID());
            this.ctx.lastSentInventoryStacks().remove(player.getUUID());
        }

        List<Integer> unsyncingInventorySlots = new ArrayList<>();
        for (int slot = 0; slot < HiveMind.MAIN_INVENTORY_SIZE; slot++) {
            if (prevState.isInventorySlotSynced(slot) && !nextState.isInventorySlotSynced(slot)) {
                unsyncingInventorySlots.add(slot);
            }
        }
        List<EquipmentSlot> unsyncingEquipSlots = new ArrayList<>();
        for (EquipmentSlot slot : new EquipmentSlot[]{
            EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
        }) {
            if (prevState.isEquipmentSlotSynced(slot) && !nextState.isEquipmentSlotSynced(slot)) {
                unsyncingEquipSlots.add(slot);
            }
        }

        if (!unsyncingInventorySlots.isEmpty() || !unsyncingEquipSlots.isEmpty()) {
            HiveMindData data = this.ctx.data();
            List<ItemStack> toDrop = new ArrayList<>();
            for (int slot : unsyncingInventorySlots) {
                ItemStack stack = hive.getItems().get(slot);
                if (!stack.isEmpty()) {
                    toDrop.add(stack.copy());
                    hive.getItems().set(slot, ItemStack.EMPTY);
                }
            }
            for (EquipmentSlot equipSlot : unsyncingEquipSlots) {
                ItemStack stack = hive.getEquipmentMap().remove(equipSlot);
                if (stack != null && !stack.isEmpty()) {
                    toDrop.add(stack.copy());
                }
            }
            if (!toDrop.isEmpty()) {
                data.setDirty();
                ServerPlayer dropTarget = resolveSlotSyncDropTarget(hiveId, initiator);
                for (ItemStack stack : toDrop) {
                    if (dropTarget != null) {
                        dropTarget.drop(stack, false, Prediction.SERVER_ONLY);
                    } else {
                        hive.addPendingSyncDrop(stack);
                    }
                }
            }
        }

        hive.setLastAppliedSlotSync(nextState);
        if (!prevState.isMainHandSynced() && nextState.isMainHandSynced()) {
            ServerPlayer slotSource = resolveSlotSyncDropTarget(hiveId, initiator);
            if (slotSource != null) {
                int adopted = Mth.clamp(
                    slotSource.getInventory().getSelectedSlot(),
                    0,
                    PersonalInventoryState.HOTBAR_SIZE - 1
                );
                if (hive.getSelectedHotbarSlot() != adopted) {
                    hive.setSelectedHotbarSlot(adopted);
                    this.ctx.data().setDirty();
                }
                syncSelectedSlotToMembers(hive, adopted, null);
            }
        }
    }

    private @Nullable ServerPlayer resolveSlotSyncDropTarget(String hiveId, @Nullable ServerPlayer initiator) {
        if (initiator != null
            && this.ctx.isAttached(initiator)
            && !initiator.isRemoved()
            && hiveId.equals(this.ctx.getAttachedHiveId(initiator.getUUID()))) {
            return initiator;
        }
        ServerPlayer best = null;
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            if (member.isRemoved()) {
                continue;
            }
            if (best == null || compareDropPriority(member, best) < 0) {
                best = member;
            }
        }
        return best;
    }

    private static int compareDropPriority(ServerPlayer a, ServerPlayer b) {
        boolean aPreferred = !a.isDeadOrDying() && !a.isSpectator();
        boolean bPreferred = !b.isDeadOrDying() && !b.isSpectator();
        if (aPreferred != bPreferred) {
            return aPreferred ? -1 : 1;
        }
        return a.getUUID().compareTo(b.getUUID());
    }

    private static final EquipmentSlot[] ROUTED_EQUIPMENT_SLOTS = {
        EquipmentSlot.OFFHAND,
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET
    };

    /**
     * Enforces BL-022.03 whenever a player enters/respawns in a Hive or its slot rules change: personal stacks kept
     * for slots that the Hive now shares are dropped at the player's feet instead of staying hidden. A dead player
     * keeps them stored until respawn, and an offline player keeps them until the next login.
     *
     * @return how many stacks were dropped
     */
    public int dropHiddenPersonalItemsOnHiveEntry(HiveMind hive, ServerPlayer player) {
        HiveMindData data = this.ctx.data();
        PersonalInventoryState personal = data.getPersonalStateIfPresent(player.getUUID());
        if (personal == null || personal.isEmpty() || player.isDeadOrDying() || player.isRemoved()) {
            // Queuing a dead player's stacks as Hive drops could hand them to another member, so keep them stored.
            return 0;
        }
        HiveMindConfig.SlotSyncState state = hive.effectiveSettings().slotSyncState();
        List<ItemStack> toDrop = new ArrayList<>();
        for (int slot = 0; slot < personal.getItems().size(); slot++) {
            if (!state.isInventorySlotSynced(slot)) {
                continue;
            }
            ItemStack hidden = personal.getItems().get(slot);
            if (!hidden.isEmpty()) {
                personal.getItems().set(slot, ItemStack.EMPTY);
                toDrop.add(hidden);
            }
        }
        for (EquipmentSlot slot : ROUTED_EQUIPMENT_SLOTS) {
            if (!state.isEquipmentSlotSynced(slot)) {
                continue;
            }
            ItemStack hidden = personal.getEquipmentMap().remove(slot);
            if (hidden != null && !hidden.isEmpty()) {
                toDrop.add(hidden);
            }
        }
        if (toDrop.isEmpty()) {
            return 0;
        }
        for (ItemStack stack : toDrop) {
            player.drop(stack, false, Prediction.SERVER_ONLY);
        }
        data.setDirty();
        return toDrop.size();
    }

    public void flushPendingSyncDrops(HiveMind hive, HiveMindData data, ServerPlayer player) {
        List<ItemStack> pending = hive.drainPendingSyncDrops();
        if (pending.isEmpty()) {
            return;
        }
        data.setDirty();
        for (ItemStack stack : pending) {
            if (!stack.isEmpty()) {
                player.drop(stack, false, Prediction.SERVER_ONLY);
            }
        }
    }

    public void broadcastInventoryChanges(ServerPlayer source) {
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        if (hiveId == null) {
            return;
        }
        this.ctx.data().setDirty();
        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            member.containerMenu.broadcastChanges();
            ((HiveLivingEntityAccess) member).hivemind$detectEquipmentUpdates();
        }
    }

    public void onPlayerSelectedSlotChanged(ServerPlayer source, int newSlot) {
        if (this.ctx.isSyncingSelectedSlot() || !this.ctx.isAttached(source)) {
            return;
        }
        HiveMind hive = this.ctx.getHiveForPlayer(source);
        if (hive == null || !hive.effectiveSettings().isMainHandSynced()) {
            return;
        }
        int clamped = Mth.clamp(newSlot, 0, PersonalInventoryState.HOTBAR_SIZE - 1);
        if (hive.getSelectedHotbarSlot() != clamped) {
            hive.setSelectedHotbarSlot(clamped);
            this.ctx.data().setDirty();
        }
        syncSelectedSlotToMembers(hive, clamped, source);
        Long lastPush = this.lastServerPushedSlotTicks.get(source.getUUID());
        if (lastPush != null && currentGameTime() - lastPush <= SELECTED_SLOT_ECHO_WINDOW_TICKS && source.connection != null) {
            // A slot pushed from another member may still be in flight to this client and would land after
            // its own change, leaving client and server on different slots; confirm the final slot (BL-022.05).
            source.connection.send(new ClientboundSetHeldSlotPacket(clamped));
            recordServerPushedSlot(source);
        }
    }

    /**
     * Ticks after a server-sent held-slot packet during which a member's own slot change is echoed back,
     * so a packet still in flight cannot leave their client on a stale slot. Must exceed the round-trip time.
     */
    static final long SELECTED_SLOT_ECHO_WINDOW_TICKS = 40L;
    private final Map<UUID, Long> lastServerPushedSlotTicks = new HashMap<>();

    private void recordServerPushedSlot(ServerPlayer player) {
        long now = currentGameTime();
        if (this.lastServerPushedSlotTicks.size() > 256) {
            this.lastServerPushedSlotTicks.values().removeIf(tick -> now - tick > SELECTED_SLOT_ECHO_WINDOW_TICKS);
        }
        this.lastServerPushedSlotTicks.put(player.getUUID(), now);
    }

    private long currentGameTime() {
        MinecraftServer server = this.ctx.server();
        return server != null && server.overworld() != null ? server.overworld().getGameTime() : 0L;
    }

    public void syncSelectedSlotToMembers(HiveMind hive, int targetSlot, @Nullable ServerPlayer skipPlayer) {
        int clamped = Mth.clamp(targetSlot, 0, PersonalInventoryState.HOTBAR_SIZE - 1);
        for (ServerPlayer member : this.ctx.getOnlineMembers(hive.getId())) {
            if (member == skipPlayer) {
                ((HiveLivingEntityAccess) member).hivemind$detectEquipmentUpdates();
                continue;
            }
            applySelectedSlotToMember(member, clamped, false);
        }
    }

    public void applySelectedSlotToMember(ServerPlayer player, int targetSlot, boolean sendPacketIfUnchanged) {
        int clamped = Mth.clamp(targetSlot, 0, PersonalInventoryState.HOTBAR_SIZE - 1);
        boolean changed = player.getInventory().getSelectedSlot() != clamped;
        if (changed && player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            player.stopUsingItem();
        }
        if (changed) {
            this.ctx.setSyncingSelectedSlot(true);
            try {
                player.getInventory().setSelectedSlot(clamped);
            } finally {
                this.ctx.setSyncingSelectedSlot(false);
            }
        }
        if ((changed || sendPacketIfUnchanged) && player.connection != null) {
            player.connection.send(new ClientboundSetHeldSlotPacket(clamped));
            recordServerPushedSlot(player);
        }
        ((HiveLivingEntityAccess) player).hivemind$detectEquipmentUpdates();
    }

    public void onPlayerStartUsingItem(ServerPlayer player, InteractionHand hand, ItemStack usedItem) {
        if (!this.ctx.isAttached(player)
            || player.isDeadOrDying()
            || player.hasInfiniteMaterials()
            || usedItem.isEmpty()
            || !(usedItem.getItem() instanceof ProjectileWeaponItem)
            || CrossbowItem.isCharged(usedItem)
            || this.ctx.activeAmmoReservations().containsKey(player.getUUID())) {
            return;
        }
        int sourceSlot = findProjectileSourceSlot(player, usedItem);
        if (sourceSlot == Inventory.NOT_FOUND_INDEX) {
            return;
        }
        ItemStack sourceStack = getSlotStack(player, sourceSlot);
        if (sourceStack.isEmpty()) {
            return;
        }
        ItemStack reserved = sourceStack.split(1);
        if (sourceStack.isEmpty()) {
            setSlotStack(player, sourceSlot, ItemStack.EMPTY);
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        this.ctx.activeAmmoReservations().put(
            player.getUUID(),
            new HiveMindContexts.AmmoReservation(player.getUUID(), hiveId, hand, usedItem.copy(), reserved, sourceSlot)
        );
        broadcastInventoryChanges(player);
    }

    public void onPlayerStopUsingItem(ServerPlayer player) {
        boolean released = releaseAmmoReservation(player, null);
        if (released) {
            this.ctx.pendingStopUseSyncs().add(player.getUUID());
        }
    }

    public void onAfterPlayerStopUsingItem(ServerPlayer player) {
        if (this.ctx.pendingStopUseSyncs().remove(player.getUUID()) && this.ctx.isAttached(player)) {
            broadcastInventoryChanges(player);
            player.inventoryMenu.sendAllDataToRemote();
            if (player.containerMenu != player.inventoryMenu) {
                player.containerMenu.sendAllDataToRemote();
            }
        }
    }

    public void onCrossbowAmmoLoaded(ServerPlayer player) {
        if (!this.ctx.isAttached(player)) {
            return;
        }
        if (releaseAmmoReservation(player, null)) {
            this.ctx.pendingStopUseSyncs().add(player.getUUID());
            broadcastInventoryChanges(player);
        }
    }

    public ItemStack getReservedProjectile(ServerPlayer player, ItemStack heldWeapon) {
        if (!this.ctx.isAttached(player) || !player.isUsingItem() || heldWeapon.isEmpty()) {
            return ItemStack.EMPTY;
        }
        HiveMindContexts.AmmoReservation reservation = this.ctx.activeAmmoReservations().get(player.getUUID());
        if (reservation == null || reservation.reservedStack().isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack activeUse = player.getUseItem();
        if (!ItemStack.isSameItem(activeUse, heldWeapon) || !ItemStack.isSameItem(reservation.weaponSnapshot(), heldWeapon)) {
            return ItemStack.EMPTY;
        }
        return reservation.reservedStack();
    }

    public boolean shouldRejectStaleOrEmptyUseItem(ServerPlayer player, ItemStack itemStack, InteractionHand hand) {
        if (!this.ctx.isAttached(player)) {
            return false;
        }
        ItemStack currentHand = player.getItemInHand(hand);
        return itemStack.isEmpty() || currentHand.isEmpty();
    }

    public boolean shouldRejectStaleUseItemOn(ServerPlayer player, ItemStack itemStack, InteractionHand hand) {
        if (!this.ctx.isAttached(player) || itemStack.isEmpty()) {
            return false;
        }
        ItemStack currentHand = player.getItemInHand(hand);
        return currentHand.isEmpty() || !ItemStack.isSameItem(currentHand, itemStack);
    }

    public boolean shouldRejectEmptyOrStaleConsume(ServerPlayer player, ItemStack stack) {
        if (!this.ctx.isAttached(player) || player.hasInfiniteMaterials()) {
            return false;
        }
        if (stack.isEmpty()) {
            return true;
        }
        if (player.isUsingItem()) {
            ItemStack currentHand = player.getItemInHand(player.getUsedItemHand());
            return currentHand.isEmpty() || !ItemStack.isSameItem(currentHand, stack);
        }
        return false;
    }

    public void onAfterServerPlayerUseItem(ServerPlayer player, InteractionHand hand, InteractionResult result) {
        if (!this.ctx.isAttached(player) || player.isUsingItem()) {
            return;
        }
        if (result.consumesAction() || player.getItemInHand(hand).isEmpty()) {
            broadcastInventoryChanges(player);
        }
    }

    public boolean releaseAmmoReservation(ServerPlayer player, @Nullable ServerPlayer dropOverride) {
        HiveMindContexts.AmmoReservation reservation = this.ctx.activeAmmoReservations().remove(player.getUUID());
        if (reservation == null) {
            return false;
        }
        ItemStack leftover = reservation.reservedStack();
        if (!leftover.isEmpty()) {
            returnReservedAmmoToPlayer(player, leftover.copyAndClear(), reservation.sourceSlot(), dropOverride);
        }
        return true;
    }

    private static void returnReservedAmmoToPlayer(
        ServerPlayer player,
        ItemStack toReturn,
        int preferredSlot,
        @Nullable ServerPlayer dropOverride
    ) {
        if (toReturn.isEmpty()) {
            return;
        }
        if (preferredSlot == Inventory.SLOT_OFFHAND) {
            ItemStack offhand = player.getOffhandItem();
            if (offhand.isEmpty()) {
                player.setItemSlot(EquipmentSlot.OFFHAND, toReturn.copyAndClear());
                return;
            }
            if (ItemStack.isSameItemSameComponents(offhand, toReturn) && offhand.getCount() < offhand.getMaxStackSize()) {
                int move = Math.min(offhand.getMaxStackSize() - offhand.getCount(), toReturn.getCount());
                offhand.grow(move);
                toReturn.shrink(move);
            }
        }
        if (!toReturn.isEmpty() && preferredSlot >= 0 && preferredSlot < Inventory.INVENTORY_SIZE) {
            ItemStack current = player.getInventory().getItem(preferredSlot);
            if (current.isEmpty()
                || (ItemStack.isSameItemSameComponents(current, toReturn)
                    && current.getCount() < current.getMaxStackSize())) {
                player.getInventory().add(preferredSlot, toReturn);
            }
        }
        if (!toReturn.isEmpty()) {
            player.getInventory().add(toReturn);
        }
        if (!toReturn.isEmpty()) {
            ServerPlayer dropTarget = dropOverride != null && !dropOverride.isRemoved() ? dropOverride : player;
            dropTarget.drop(toReturn.copyAndClear(), false, Prediction.SERVER_ONLY);
        }
    }

    private static int findProjectileSourceSlot(ServerPlayer player, ItemStack heldWeapon) {
        if (!(heldWeapon.getItem() instanceof ProjectileWeaponItem weaponItem)) {
            return Inventory.NOT_FOUND_INDEX;
        }
        Predicate<ItemStack> supportedHeld = weaponItem.getSupportedHeldProjectiles();
        if (supportedHeld.test(player.getOffhandItem())) {
            return Inventory.SLOT_OFFHAND;
        }
        int selectedSlot = player.getInventory().getSelectedSlot();
        if (supportedHeld.test(player.getMainHandItem())) {
            return selectedSlot;
        }
        Predicate<ItemStack> allSupported = weaponItem.getAllSupportedProjectiles();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (allSupported.test(inventory.getItem(i))) {
                return i;
            }
        }
        return Inventory.NOT_FOUND_INDEX;
    }

    private static ItemStack getSlotStack(ServerPlayer player, int slot) {
        if (slot == Inventory.SLOT_OFFHAND) {
            return player.getOffhandItem();
        }
        return player.getInventory().getItem(slot);
    }

    private static void setSlotStack(ServerPlayer player, int slot, ItemStack stack) {
        if (slot == Inventory.SLOT_OFFHAND) {
            player.setItemSlot(EquipmentSlot.OFFHAND, stack);
        } else {
            player.getInventory().setItem(slot, stack);
        }
    }

    private ItemStack maskReservedAmmoOutboundStack(ServerPlayer player, int inventorySlot, ItemStack outboundStack) {
        HiveMindContexts.AmmoReservation reservation = this.ctx.activeAmmoReservations().get(player.getUUID());
        if (reservation == null
            || reservation.reservedStack().isEmpty()
            || reservation.sourceSlot() != inventorySlot) {
            return outboundStack;
        }
        ItemStack reserved = reservation.reservedStack();
        if (outboundStack.isEmpty()) {
            return reserved.copy();
        }
        if (ItemStack.isSameItemSameComponents(outboundStack, reserved)) {
            int combined = Math.min(outboundStack.getMaxStackSize(), outboundStack.getCount() + reserved.getCount());
            return outboundStack.copyWithCount(combined);
        }
        return outboundStack;
    }

    public @Nullable Packet<?> filterOrDeferSharedHeldItemUpdate(ServerPlayer player, Packet<?> packet) {
        if (!this.ctx.isAttached(player) || player.isDeadOrDying()) {
            return packet;
        }

        if (packet instanceof ClientboundSetPlayerInventoryPacket inventoryPacket) {
            int inventorySlot = inventoryPacket.slot();
            ItemStack outboundStack = inventoryPacket.contents();
            if (shouldMaskOutboundSlot(player, inventorySlot, outboundStack)) {
                this.ctx.deferredHeldItemSyncs().add(player.getUUID());
                return null;
            }
            ItemStack adjustedStack = maskReservedAmmoOutboundStack(player, inventorySlot, outboundStack);
            recordLastSentSlotStack(player, inventorySlot, adjustedStack);
            if (adjustedStack != outboundStack) {
                return new ClientboundSetPlayerInventoryPacket(inventorySlot, adjustedStack);
            }
            return packet;
        }

        if (packet instanceof ClientboundContainerSetSlotPacket containerPacket) {
            int inventorySlot = resolvePlayerInventorySlot(player, containerPacket);
            if (inventorySlot == Inventory.NOT_FOUND_INDEX) {
                return packet;
            }
            ItemStack outboundStack = containerPacket.getItem();
            if (shouldMaskOutboundSlot(player, inventorySlot, outboundStack)) {
                this.ctx.deferredHeldItemSyncs().add(player.getUUID());
                return null;
            }
            ItemStack adjustedStack = maskReservedAmmoOutboundStack(player, inventorySlot, outboundStack);
            recordLastSentSlotStack(player, inventorySlot, adjustedStack);
            if (adjustedStack != outboundStack) {
                return new ClientboundContainerSetSlotPacket(
                    containerPacket.getContainerId(),
                    containerPacket.getStateId(),
                    containerPacket.getSlot(),
                    adjustedStack
                );
            }
            return packet;
        }

        if (packet instanceof ClientboundContainerSetContentPacket contentPacket) {
            AbstractContainerMenu menu = resolveMenuForContainerId(player, contentPacket.containerId());
            if (menu == null) {
                return packet;
            }
            List<ItemStack> items = contentPacket.items();
            int limit = Math.min(items.size(), menu.slots.size());
            List<ItemStack> maskedItems = null;
            for (int i = 0; i < limit; i++) {
                Slot menuSlot = menu.getSlot(i);
                if (menuSlot.container != player.getInventory()) {
                    continue;
                }
                int inventorySlot = menuSlot.getContainerSlot();
                ItemStack outboundStack = items.get(i);
                if (shouldMaskOutboundSlot(player, inventorySlot, outboundStack)) {
                    if (maskedItems == null) {
                        maskedItems = new ArrayList<>(items);
                    }
                    ItemStack authoritativeStack = player.getInventory().getItem(inventorySlot);
                    maskedItems.set(i, getLastSentSlotStack(player, inventorySlot, authoritativeStack).copy());
                    this.ctx.deferredHeldItemSyncs().add(player.getUUID());
                } else {
                    ItemStack adjustedStack = maskReservedAmmoOutboundStack(player, inventorySlot, outboundStack);
                    if (adjustedStack != outboundStack) {
                        if (maskedItems == null) {
                            maskedItems = new ArrayList<>(items);
                        }
                        maskedItems.set(i, adjustedStack);
                    }
                    recordLastSentSlotStack(player, inventorySlot, adjustedStack);
                }
            }
            if (maskedItems != null) {
                return new ClientboundContainerSetContentPacket(
                    contentPacket.containerId(),
                    contentPacket.stateId(),
                    maskedItems,
                    contentPacket.carriedItem()
                );
            }
        }

        return packet;
    }

    private boolean shouldMaskOutboundSlot(ServerPlayer player, int inventorySlot, ItemStack outboundStack) {
        if (!isProtectedSharedHandSlot(player, inventorySlot)) {
            return false;
        }
        ItemStack authoritativeStack = player.getInventory().getItem(inventorySlot);
        ItemStack lastClientStack = getLastSentSlotStack(player, inventorySlot, authoritativeStack);
        if (!isAuthoritativelyUsable(authoritativeStack)
            || !isAuthoritativelyUsable(outboundStack)
            || !ItemStack.isSameItem(lastClientStack, authoritativeStack)) {
            this.ctx.deferredHeldItemSyncs().remove(player.getUUID());
            return false;
        }
        return true;
    }

    private static @Nullable AbstractContainerMenu resolveMenuForContainerId(ServerPlayer player, int containerId) {
        if (containerId == player.containerMenu.containerId) {
            return player.containerMenu;
        }
        if (containerId == player.inventoryMenu.containerId) {
            return player.inventoryMenu;
        }
        return null;
    }

    private void recordLastSentSlotStack(ServerPlayer player, int inventorySlot, ItemStack stack) {
        if (inventorySlot < 0) {
            return;
        }
        Map<Integer, ItemStack> slots = this.ctx.lastSentInventoryStacks()
            .computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
        ItemStack existing = slots.get(inventorySlot);
        if (existing != null && ItemStack.matches(existing, stack)) {
            return;
        }
        slots.put(inventorySlot, stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
    }

    private ItemStack getLastSentSlotStack(ServerPlayer player, int inventorySlot, ItemStack fallback) {
        Map<Integer, ItemStack> slots = this.ctx.lastSentInventoryStacks().get(player.getUUID());
        if (slots == null) {
            return fallback;
        }
        ItemStack recorded = slots.get(inventorySlot);
        return recorded != null ? recorded : fallback;
    }

    private static int resolvePlayerInventorySlot(
        ServerPlayer player,
        ClientboundContainerSetSlotPacket packet
    ) {
        AbstractContainerMenu menu = resolveMenuForContainerId(player, packet.getContainerId());
        if (menu == null || !menu.isValidSlotIndex(packet.getSlot())) {
            return Inventory.NOT_FOUND_INDEX;
        }
        Slot menuSlot = menu.getSlot(packet.getSlot());
        return menuSlot.container == player.getInventory()
            ? menuSlot.getContainerSlot()
            : Inventory.NOT_FOUND_INDEX;
    }

    private boolean isProtectedSharedHandSlot(ServerPlayer player, int inventorySlot) {
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        HiveSettings settings = hive != null ? hive.effectiveSettings() : HiveMindConfig.toHiveSettings();
        boolean mining = ((HiveServerPlayerGameModeAccess) player.gameMode).hivemind$isDestroyingOrDelayedBlock();
        int selectedSlot = player.getInventory().getSelectedSlot();
        if (mining && inventorySlot == selectedSlot && settings.isHotbarSlotSynced(inventorySlot)) {
            return true;
        }
        if (!player.isUsingItem()) {
            return false;
        }
        if (player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            return inventorySlot == selectedSlot && settings.isHotbarSlotSynced(inventorySlot);
        }
        return inventorySlot == Inventory.SLOT_OFFHAND
            && settings.isEquipmentSlotSynced(EquipmentSlot.OFFHAND);
    }

    private static boolean isAuthoritativelyUsable(ItemStack stack) {
        return !stack.isEmpty() && !stack.isBroken();
    }

    public void flushDeferredHeldItemSyncs() {
        if (this.ctx.deferredHeldItemSyncs().isEmpty()) {
            return;
        }
        MinecraftServer server = this.ctx.server();
        Iterator<UUID> iterator = this.ctx.deferredHeldItemSyncs().iterator();
        while (iterator.hasNext()) {
            UUID playerId = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null || !this.ctx.isAttached(player)) {
                iterator.remove();
                continue;
            }
            if (player.isUsingItem()
                || ((HiveServerPlayerGameModeAccess) player.gameMode).hivemind$isDestroyingOrDelayedBlock()) {
                continue;
            }

            iterator.remove();
            player.containerMenu.sendAllDataToRemote();
            if (player.containerMenu != player.inventoryMenu) {
                player.inventoryMenu.sendAllDataToRemote();
            }
        }
    }
}
