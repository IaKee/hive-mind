package net.iakee.oneinventorymanyregrets.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OIMRHudOverlayTest {
    @Test
    void damageUsesHalfHeartUnitsAndRoundsPositiveRemaindersUp() {
        assertEquals(1, OIMRHudOverlay.damageUnits(0.1F));
        assertEquals(1, OIMRHudOverlay.damageUnits(1.0F));
        assertEquals(2, OIMRHudOverlay.damageUnits(1.01F));
        assertEquals(10, OIMRHudOverlay.damageUnits(10.0F));
    }

    @Test
    void damageAmountMatchesTheHeartUnitsShownToThePlayer() {
        assertEquals("-1", OIMRHudOverlay.formatDamageAmount(0.1F));
        assertEquals("-5", OIMRHudOverlay.formatDamageAmount(5.0F));
        assertEquals("-10", OIMRHudOverlay.formatDamageAmount(10.0F));
        assertEquals("-999+", OIMRHudOverlay.formatDamageAmount(Float.POSITIVE_INFINITY));
    }
}
