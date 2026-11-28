package net.iakee.hivemind.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveTickStateTest {
    @Test
    void tickClaimsAllowSingleClaimPerGameTime() {
        HiveTickState state = new HiveTickState();

        assertTrue(state.tryClaimFoodTick(100L));
        assertFalse(state.tryClaimFoodTick(100L));
        assertTrue(state.tryClaimFoodTick(101L));

        assertTrue(state.tryClaimPeacefulRegenTick(100L));
        assertFalse(state.tryClaimPeacefulRegenTick(100L));

        assertTrue(state.tryClaimEnvironmentTick(200L));
        assertFalse(state.tryClaimEnvironmentTick(200L));

        assertTrue(state.tryClaimFreezeIncrement(300L));
        assertFalse(state.tryClaimFreezeIncrement(300L));

        state.resetAll();
        assertTrue(state.tryClaimFoodTick(100L));
        assertTrue(state.tryClaimEnvironmentTick(200L));
    }

    @Test
    void hazardWindowTracksMaxPreCooldownAndSharedDamage() {
        HiveTickState state = new HiveTickState();
        UUID primary = UUID.randomUUID();
        UUID secondary = UUID.randomUUID();

        assertNull(state.getHazardWindowIfPresent(HiveTickState.HazardCapCategory.LAVA));
        HiveTickState.HazardWindowState window = state.getOrCreateHazardWindow(HiveTickState.HazardCapCategory.LAVA);
        window.resetWindow(50L, 4.0F, primary);
        window.updateMaxPreCooldownDamage(3.0F);
        assertEquals(4.0F, window.getMaxPreCooldownDamage());
        window.updateMaxPreCooldownDamage(6.5F);
        assertEquals(6.5F, window.getMaxPreCooldownDamage());

        window.recordSharedDamageReceived(secondary, 1.5F);
        window.recordSharedDamageReceived(secondary, 0.5F);
        assertEquals(2.0F, window.getSharedDamageReceived(secondary));
        assertEquals(primary, window.getPrimarySourcePlayer());
        assertNotNull(state.getHazardWindowIfPresent(HiveTickState.HazardCapCategory.LAVA));

        state.clearHazardWindows();
        assertNull(state.getHazardWindowIfPresent(HiveTickState.HazardCapCategory.LAVA));
    }
}
