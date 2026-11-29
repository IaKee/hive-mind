package net.iakee.hivemind.client;

import net.iakee.hivemind.network.HiveMindSharedStoragePayload;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ClientSharedStorageStateTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void resetState() {
        ClientSharedStorageState.reset();
    }

    @Test
    void tracksActiveContainerIdAndClearsOnMismatchOrClose() {
        UUID opener = UUID.randomUUID();
        ClientSharedStorageState.update(HiveMindSharedStoragePayload.opened(42, opener, "Alice"));

        assertEquals(42, ClientSharedStorageState.getContainerId());
        assertEquals(opener, ClientSharedStorageState.getOpenerUuid());

        AbstractContainerMenu matchingMenu = dummyMenu(42);
        AbstractContainerMenu otherMenu = dummyMenu(99);

        assertEquals("Alice", ClientSharedStorageState.getOpenerNameForMenu(matchingMenu));
        assertNull(ClientSharedStorageState.getOpenerNameForMenu(otherMenu));

        ClientSharedStorageState.clearIfContainerId(99);
        assertEquals("Alice", ClientSharedStorageState.getOpenerNameForMenu(matchingMenu));

        ClientSharedStorageState.clearIfContainerId(42);
        assertNull(ClientSharedStorageState.getOpenerNameForMenu(matchingMenu));
    }

    private static AbstractContainerMenu dummyMenu(int containerId) {
        return new AbstractContainerMenu(MenuType.GENERIC_9x3, containerId) {
            @Override
            public ItemStack quickMoveStack(Player player, int slotIndex) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        };
    }
}
