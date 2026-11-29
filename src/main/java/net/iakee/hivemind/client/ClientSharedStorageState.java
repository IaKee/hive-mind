package net.iakee.hivemind.client;

import net.iakee.hivemind.network.HiveMindSharedStoragePayload;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * Client-side tracker of the currently open Hive Shared Storage session (who opened it).
 */
public final class ClientSharedStorageState {
    private static boolean active = false;
    private static int containerId = -1;
    private static @Nullable UUID openerUuid = null;
    private static String openerName = "";

    private ClientSharedStorageState() {
    }

    public static void update(HiveMindSharedStoragePayload payload) {
        if (payload == null || !payload.active() || payload.openerName().isBlank()) {
            if (payload != null && payload.containerId() == containerId) {
                reset();
            } else if (payload == null) {
                reset();
            }
            return;
        }
        active = true;
        containerId = payload.containerId();
        openerUuid = payload.openerUuid();
        openerName = payload.openerName();
    }

    public static void clearIfContainerId(int closedContainerId) {
        if (active && containerId == closedContainerId) {
            reset();
        }
    }

    public static void reset() {
        active = false;
        containerId = -1;
        openerUuid = null;
        openerName = "";
    }

    public static @Nullable String getOpenerNameForMenu(@Nullable AbstractContainerMenu menu) {
        if (!active || menu == null || menu.containerId != containerId || openerName.isBlank()) {
            return null;
        }
        return openerName;
    }

    public static @Nullable UUID getOpenerUuid() {
        return active ? openerUuid : null;
    }

    public static int getContainerId() {
        return active ? containerId : -1;
    }
}
