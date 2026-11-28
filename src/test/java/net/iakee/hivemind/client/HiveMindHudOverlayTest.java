package net.iakee.hivemind.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HiveMindHudOverlayTest {
    @Test
    void damageUsesHalfHeartUnitsAndRoundsPositiveRemaindersUp() {
        assertEquals(1, HiveMindHudOverlay.damageUnits(0.1F));
        assertEquals(1, HiveMindHudOverlay.damageUnits(1.0F));
        assertEquals(2, HiveMindHudOverlay.damageUnits(1.01F));
        assertEquals(10, HiveMindHudOverlay.damageUnits(10.0F));
    }

    @Test
    void damageAmountMatchesTheHeartUnitsShownToThePlayer() {
        assertEquals("-1", HiveMindHudOverlay.formatDamageAmount(0.1F));
        assertEquals("-5", HiveMindHudOverlay.formatDamageAmount(5.0F));
        assertEquals("-10", HiveMindHudOverlay.formatDamageAmount(10.0F));
        assertEquals("-999+", HiveMindHudOverlay.formatDamageAmount(Float.POSITIVE_INFINITY));
    }
}
