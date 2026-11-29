package net.iakee.hivemind.core.service;

import net.iakee.hivemind.core.HiveContainerMenuAccess;
import net.iakee.hivemind.core.HiveEnderChestAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveStorageMenuAccess;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindSharedStoragePayload;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates opt-in Shared Storage UI broadcasting across Hive members and enforces
 * deterministic stale-state click rejection to prevent concurrent item duplication.
 */
public final class SharedStorageService {
    private final HiveMindContexts.SharedStorage ctx;
    private final Map<String, SharedStorageSession> activeSessionsByHive = new HashMap<>();
    private long nextSessionId = 1L;
    private boolean openingRemoteMenu = false;

    public SharedStorageService(HiveMindContexts.SharedStorage ctx) {
        this.ctx = ctx;
    }

    public void resetTransientState() {
        for (SharedStorageSession session : this.activeSessionsByHive.values()) {
            session.invalidated = true;
        }
        this.activeSessionsByHive.clear();
        this.openingRemoteMenu = false;
    }

    public static boolean isSupportedStorageMenu(@Nullable AbstractContainerMenu menu) {
        return menu instanceof ChestMenu
            || menu instanceof ShulkerBoxMenu
            || menu instanceof HopperMenu
            || menu instanceof DispenserMenu;
    }

    public static @Nullable Container extractStorageContainer(@Nullable AbstractContainerMenu menu) {
        if (menu instanceof HiveStorageMenuAccess access) {
            return access.hivemind$getStorageContainer();
        }
        return null;
    }

    public static boolean isRemoteSharedStorageMenu(@Nullable AbstractContainerMenu menu) {
        return extractStorageContainer(menu) instanceof RemoteSharedContainer;
    }

    public void onPlayerOpenedMenu(
        ServerPlayer opener,
        @Nullable MenuProvider provider,
        @Nullable AbstractContainerMenu openedMenu
    ) {
        if (this.openingRemoteMenu
            || provider == null
            || openedMenu == null
            || opener.level().isClientSide()
            || !this.ctx.isAttached(opener)
            || opener.isDeadOrDying()
            || opener.isSpectator()
            || opener.hasDisconnected()
            || !isSupportedStorageMenu(openedMenu)) {
            return;
        }

        Container targetContainer = extractStorageContainer(openedMenu);
        if (targetContainer == null || targetContainer instanceof RemoteSharedContainer) {
            return;
        }

        String hiveId = this.ctx.getAttachedHiveId(opener.getUUID());
        if (hiveId == null) {
            return;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null || !hive.effectiveSettings().sharedStorage()) {
            return;
        }

        EnderChestBlockEntity activeEnderChest = targetContainer instanceof HiveEnderChestAccess enderAccess
            ? enderAccess.hivemind$getActiveChest()
            : null;
        int rows = openedMenu instanceof ChestMenu chestMenu ? chestMenu.getRowCount() : 0;
        String openerName = opener.getGameProfile().name();
        Component title = provider.getDisplayName();

        SharedStorageSession previous = this.activeSessionsByHive.remove(hiveId);
        if (previous != null) {
            previous.invalidated = true;
        }

        SharedStorageSession session = new SharedStorageSession(
            this.nextSessionId++,
            hiveId,
            opener.getUUID(),
            openerName,
            targetContainer,
            activeEnderChest,
            openedMenu.getType(),
            rows,
            title
        );
        this.activeSessionsByHive.put(hiveId, session);

        HiveMindNetworking.sendSharedStorageState(
            opener,
            HiveMindSharedStoragePayload.opened(openedMenu.containerId, opener.getUUID(), openerName)
        );

        boolean returnedAnyInventoryItems = false;
        this.openingRemoteMenu = true;
        try {
            for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
                if (member == opener
                    || member.isRemoved()
                    || member.isDeadOrDying()
                    || member.isSpectator()
                    || member.hasDisconnected()) {
                    continue;
                }
                if (member.isUsingItem()) {
                    member.stopUsingItem();
                }
                if (member.containerMenu == member.inventoryMenu) {
                    if (!member.inventoryMenu.getCarried().isEmpty()
                        || !member.inventoryMenu.getCraftSlots().isEmpty()) {
                        member.inventoryMenu.removed(member);
                        member.inventoryMenu.sendAllDataToRemote();
                        returnedAnyInventoryItems = true;
                    }
                }
                RemoteSharedContainer remoteContainer = new RemoteSharedContainer(this, session, targetContainer);
                MenuProvider remoteProvider = new SimpleMenuProvider(
                    (containerId, playerInventory, viewer) -> createMirrorMenu(session, containerId, playerInventory, remoteContainer),
                    title
                );
                OptionalInt openedId = member.openMenu(remoteProvider);
                if (openedId.isPresent()) {
                    session.remoteViewerUuids.add(member.getUUID());
                    HiveMindNetworking.sendSharedStorageState(
                        member,
                        HiveMindSharedStoragePayload.opened(openedId.getAsInt(), opener.getUUID(), openerName)
                    );
                }
            }
        } finally {
            this.openingRemoteMenu = false;
        }

        if (returnedAnyInventoryItems) {
            this.ctx.inventoryAndAmmo().broadcastInventoryChanges(opener);
        }
    }

    public boolean shouldRejectStaleContainerClick(ServerPlayer player, ServerboundContainerClickPacket packet) {
        if (player.isSpectator() || player.isDeadOrDying()) {
            return false;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (menu.containerId != packet.containerId()) {
            return false;
        }
        if (!this.ctx.isAttached(player)) {
            return false;
        }

        boolean guardedStorageMenu = isRemoteSharedStorageMenu(menu);
        if (!guardedStorageMenu && isSupportedStorageMenu(menu)) {
            HiveMind hive = this.ctx.getHiveForPlayer(player);
            guardedStorageMenu = hive != null && hive.effectiveSettings().sharedStorage();
        }
        if (!guardedStorageMenu) {
            return false;
        }

        if (!menu.stillValid(player)) {
            player.closeContainer();
            this.ctx.inventoryAndAmmo().broadcastInventoryChanges(player);
            return true;
        }

        if (packet.stateId() != menu.getStateId()) {
            ((HiveContainerMenuAccess) menu).hivemind$resetQuickCraft();
            menu.broadcastFullState();
            return true;
        }

        return false;
    }

    public void onAfterContainerClick(ServerPlayer source) {
        this.ctx.inventoryAndAmmo().broadcastInventoryChanges(source);
    }

    public void onPlayerClosedContainer(ServerPlayer player) {
        UUID playerUuid = player.getUUID();
        for (SharedStorageSession session : this.activeSessionsByHive.values()) {
            session.remoteViewerUuids.remove(playerUuid);
        }
        if (this.ctx.isAttached(player) && !player.isDeadOrDying()) {
            this.ctx.inventoryAndAmmo().broadcastInventoryChanges(player);
        }
    }

    public void onPlayerDetached(ServerPlayer player) {
        UUID playerUuid = player.getUUID();
        if (isRemoteSharedStorageMenu(player.containerMenu) && !player.isDeadOrDying()) {
            player.closeContainer();
        }
        for (SharedStorageSession session : List.copyOf(this.activeSessionsByHive.values())) {
            session.remoteViewerUuids.remove(playerUuid);
            if (session.openerUuid.equals(playerUuid)) {
                invalidateAndCloseSession(session);
            }
        }
    }

    public void onHiveSettingsChanged(HiveMind hive) {
        if (hive == null || hive.effectiveSettings().sharedStorage()) {
            return;
        }
        SharedStorageSession session = this.activeSessionsByHive.get(hive.getId());
        if (session != null) {
            invalidateAndCloseSession(session);
        }
    }

    public void onConfigChanged() {
        for (SharedStorageSession session : List.copyOf(this.activeSessionsByHive.values())) {
            HiveMind hive = this.ctx.data().getIfPresent(session.hiveId);
            if (hive == null || !hive.effectiveSettings().sharedStorage()) {
                invalidateAndCloseSession(session);
            }
        }
    }

    public void onEndServerTick() {
        if (this.activeSessionsByHive.isEmpty()) {
            return;
        }
        for (SharedStorageSession session : List.copyOf(this.activeSessionsByHive.values())) {
            if (!isSessionValidForOpener(session)) {
                invalidateAndCloseSession(session);
                continue;
            }
            for (UUID viewerUuid : List.copyOf(session.remoteViewerUuids)) {
                ServerPlayer viewer = this.ctx.server().getPlayerList().getPlayer(viewerUuid);
                if (viewer == null || !isRemoteMenuForSession(viewer.containerMenu, session)) {
                    session.remoteViewerUuids.remove(viewerUuid);
                    continue;
                }
                if (!isSessionValidForViewer(session, viewer)) {
                    viewer.closeContainer();
                    session.remoteViewerUuids.remove(viewerUuid);
                    continue;
                }
                viewer.containerMenu.broadcastChanges();
            }
        }
    }

    public @Nullable SharedStorageSession getActiveSession(String hiveId) {
        return this.activeSessionsByHive.get(hiveId);
    }

    private void invalidateAndCloseSession(SharedStorageSession session) {
        session.invalidated = true;
        this.activeSessionsByHive.remove(session.hiveId, session);
        for (UUID viewerUuid : List.copyOf(session.remoteViewerUuids)) {
            ServerPlayer viewer = this.ctx.server().getPlayerList().getPlayer(viewerUuid);
            if (viewer != null && isRemoteMenuForSession(viewer.containerMenu, session)) {
                viewer.closeContainer();
                if (this.ctx.isAttached(viewer) && !viewer.isDeadOrDying()) {
                    this.ctx.inventoryAndAmmo().broadcastInventoryChanges(viewer);
                }
            }
        }
        session.remoteViewerUuids.clear();
    }

    private boolean isSessionValidForOpener(SharedStorageSession session) {
        if (session.invalidated || this.activeSessionsByHive.get(session.hiveId) != session) {
            return false;
        }
        HiveMind hive = this.ctx.data().getIfPresent(session.hiveId);
        if (hive == null || !hive.effectiveSettings().sharedStorage()) {
            return false;
        }
        ServerPlayer opener = this.ctx.server().getPlayerList().getPlayer(session.openerUuid);
        if (opener == null
            || opener.isRemoved()
            || opener.isDeadOrDying()
            || opener.isSpectator()
            || opener.hasDisconnected()
            || !session.hiveId.equals(this.ctx.getAttachedHiveId(opener.getUUID()))) {
            return false;
        }
        if (session.activeEnderChest != null) {
            return session.activeEnderChest.stillValid(opener);
        }
        return session.targetContainer.stillValid(opener);
    }

    private boolean isSessionValidForViewer(SharedStorageSession session, Player viewer) {
        if (!(viewer instanceof ServerPlayer serverViewer)) {
            return false;
        }
        if (serverViewer.isRemoved()
            || serverViewer.isDeadOrDying()
            || serverViewer.isSpectator()
            || serverViewer.hasDisconnected()) {
            return false;
        }
        if (!session.hiveId.equals(this.ctx.getAttachedHiveId(serverViewer.getUUID()))) {
            return false;
        }
        return isSessionValidForOpener(session);
    }

    private static boolean isRemoteMenuForSession(@Nullable AbstractContainerMenu menu, SharedStorageSession session) {
        return extractStorageContainer(menu) instanceof RemoteSharedContainer remote
            && remote.session == session;
    }

    private static AbstractContainerMenu createMirrorMenu(
        SharedStorageSession session,
        int containerId,
        Inventory playerInventory,
        Container remoteContainer
    ) {
        if (session.menuType == MenuType.SHULKER_BOX) {
            return new ShulkerBoxMenu(containerId, playerInventory, remoteContainer);
        }
        if (session.menuType == MenuType.HOPPER) {
            return new HopperMenu(containerId, playerInventory, remoteContainer);
        }
        if (session.menuType == MenuType.GENERIC_3x3) {
            return new DispenserMenu(containerId, playerInventory, remoteContainer);
        }
        int rows = Math.max(1, Math.min(6, session.rows));
        return new ChestMenu(session.menuType, containerId, playerInventory, remoteContainer, rows);
    }

    public static final class SharedStorageSession {
        public final long sessionId;
        public final String hiveId;
        public final UUID openerUuid;
        public final String openerName;
        public final Container targetContainer;
        public final @Nullable EnderChestBlockEntity activeEnderChest;
        public final MenuType<?> menuType;
        public final int rows;
        public final Component title;
        final Set<UUID> remoteViewerUuids = new LinkedHashSet<>();
        boolean invalidated = false;

        private SharedStorageSession(
            long sessionId,
            String hiveId,
            UUID openerUuid,
            String openerName,
            Container targetContainer,
            @Nullable EnderChestBlockEntity activeEnderChest,
            MenuType<?> menuType,
            int rows,
            Component title
        ) {
            this.sessionId = sessionId;
            this.hiveId = hiveId;
            this.openerUuid = openerUuid;
            this.openerName = openerName;
            this.targetContainer = targetContainer;
            this.activeEnderChest = activeEnderChest;
            this.menuType = menuType;
            this.rows = rows;
            this.title = title;
        }
    }

    /**
     * Distance-independent remote proxy over the opened storage {@link Container}.
     * Suppresses block-entity opener counting so distant viewers never desync lid animations or Ender Chest state.
     */
    public static final class RemoteSharedContainer implements Container {
        private final SharedStorageService service;
        private final SharedStorageSession session;
        private final Container delegate;

        private RemoteSharedContainer(
            SharedStorageService service,
            SharedStorageSession session,
            Container delegate
        ) {
            this.service = service;
            this.session = session;
            this.delegate = delegate;
        }

        @Override
        public int getContainerSize() {
            return this.delegate.getContainerSize();
        }

        @Override
        public boolean isEmpty() {
            return this.delegate.isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            if (this.session.invalidated) {
                return ItemStack.EMPTY;
            }
            return this.delegate.getItem(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int count) {
            if (this.session.invalidated) {
                return ItemStack.EMPTY;
            }
            return this.delegate.removeItem(slot, count);
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            if (this.session.invalidated) {
                return ItemStack.EMPTY;
            }
            return this.delegate.removeItemNoUpdate(slot);
        }

        @Override
        public void setItem(int slot, ItemStack itemStack) {
            if (this.session.invalidated) {
                return;
            }
            this.delegate.setItem(slot, itemStack);
        }

        @Override
        public int getMaxStackSize() {
            return this.delegate.getMaxStackSize();
        }

        @Override
        public int getMaxStackSize(ItemStack itemStack) {
            return this.delegate.getMaxStackSize(itemStack);
        }

        @Override
        public void setChanged() {
            this.delegate.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return this.service.isSessionValidForViewer(this.session, player);
        }

        @Override
        public void startOpen(ContainerUser containerUser) {
            // Intentional no-op: only the local opener drives physical container open-count & lid animation.
        }

        @Override
        public void stopOpen(ContainerUser containerUser) {
            // Intentional no-op: prevents remote close from clearing PlayerEnderChestContainer.activeChest.
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack itemStack) {
            return !this.session.invalidated && this.delegate.canPlaceItem(slot, itemStack);
        }

        @Override
        public boolean canTakeItem(Container into, int slot, ItemStack itemStack) {
            return !this.session.invalidated && this.delegate.canTakeItem(into, slot, itemStack);
        }

        @Override
        public void clearContent() {
            if (!this.session.invalidated) {
                this.delegate.clearContent();
            }
        }
    }
}
