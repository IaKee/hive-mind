package net.iakee.hivemind.config;

import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveSettingsTest {
    @Test
    void defaultsAndSanitizationClampRangesAndCoupledMainHand() {
        HiveSettings defaults = HiveSettings.defaults();
        assertEquals(100, defaults.affinity());
        assertTrue(defaults.syncHotbar());
        assertFalse(defaults.syncMainHand());
        assertFalse(defaults.syncOffHand());
        assertFalse(defaults.sharedStorage());
        assertTrue(defaults.isHotbarSlotSynced(0));
        assertFalse(defaults.isMainHandSynced());
        assertFalse(defaults.isEquipmentSlotSynced(EquipmentSlot.MAINHAND));
        assertFalse(defaults.isEquipmentSlotSynced(EquipmentSlot.OFFHAND));

        HiveSettings mainHandOn = defaults.withBooleanSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, true).sanitized();
        assertTrue(mainHandOn.isMainHandSynced());
        assertTrue(mainHandOn.isEquipmentSlotSynced(EquipmentSlot.MAINHAND));

        HiveSettings custom = mainHandOn
            .withAffinity(250)
            .withHungerWeight(-1.0F)
            .withXpWeight(100.0F)
            .withSharedMobSoundVolume(-5)
            .withBooleanSetting(HiveMindConfig.KEY_SYNC_HOTBAR, false)
            .withBooleanSetting(HiveMindConfig.KEY_SHARED_STORAGE, true)
            .sanitized();

        assertEquals(HiveMindConfig.MAX_AFFINITY, custom.affinity());
        assertEquals(HiveMindConfig.MIN_HUNGER_WEIGHT, custom.hungerWeight());
        assertEquals(HiveMindConfig.MAX_XP_WEIGHT, custom.xpWeight());
        assertEquals(HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME, custom.sharedMobSoundVolume());
        assertTrue(custom.sharedStorage());
        assertFalse(custom.isHotbarSlotSynced(0));
        assertFalse(custom.isMainHandSynced());
        assertFalse(custom.isEquipmentSlotSynced(EquipmentSlot.MAINHAND));

        HiveSettings reCoupled = custom.withBooleanSetting(HiveMindConfig.KEY_SYNC_HOTBAR, true);
        assertTrue(reCoupled.isHotbarSlotSynced(0));
        assertTrue(reCoupled.isMainHandSynced());
        assertTrue(reCoupled.isEquipmentSlotSynced(EquipmentSlot.MAINHAND));
    }
}
