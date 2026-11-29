package net.iakee.hivemind.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HiveMindHudOverlayTest {
    @Test
    void damageUsesHalfHeartUnitsAndRoundsPositiveRemaindersUp() {
        assertEquals(0, HiveMindHudOverlay.damageUnits(0.0F));
        assertEquals(0, HiveMindHudOverlay.damageUnits(-2.0F));
        assertEquals(1, HiveMindHudOverlay.damageUnits(0.1F));
        assertEquals(1, HiveMindHudOverlay.damageUnits(1.0F));
        assertEquals(2, HiveMindHudOverlay.damageUnits(1.01F));
        assertEquals(10, HiveMindHudOverlay.damageUnits(10.0F));
        assertEquals(24, HiveMindHudOverlay.damageUnits(24.0F));
        assertEquals(999, HiveMindHudOverlay.damageUnits(Float.NaN));
    }

    @Test
    void damageAmountMatchesTheHeartUnitsShownToThePlayer() {
        assertEquals("-1", HiveMindHudOverlay.formatDamageAmount(0.1F));
        assertEquals("-5", HiveMindHudOverlay.formatDamageAmount(5.0F));
        assertEquals("-10", HiveMindHudOverlay.formatDamageAmount(10.0F));
        assertEquals("-24", HiveMindHudOverlay.formatDamageAmount(24.0F));
        assertEquals("-999+", HiveMindHudOverlay.formatDamageAmount(10000.0F));
        assertEquals("-999+", HiveMindHudOverlay.formatDamageAmount(Float.POSITIVE_INFINITY));
        assertEquals("-999+", HiveMindHudOverlay.formatDamageAmount(Float.NaN));
    }

    @Test
    void foodAmountFormatsDrumsticksWithZeroAndHalfPrecision() {
        assertEquals("+0", HiveMindHudOverlay.formatFoodAmount(-3));
        assertEquals("+0", HiveMindHudOverlay.formatFoodAmount(0));
        assertEquals("+0.5", HiveMindHudOverlay.formatFoodAmount(1));
        assertEquals("+2", HiveMindHudOverlay.formatFoodAmount(4));
        assertEquals("+2.5", HiveMindHudOverlay.formatFoodAmount(5));
    }
}
