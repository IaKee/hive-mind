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
        assertEquals(HiveInvitePermission.LEADER_ONLY, defaults.invitePermission());

        HiveSettings leaderOnly = defaults.withInvitePermission(HiveInvitePermission.LEADER_ONLY);
        assertEquals(HiveInvitePermission.LEADER_ONLY, leaderOnly.invitePermission());

        HiveSettings mainHandOn = defaults.withBooleanSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, true).sanitized();
        assertTrue(mainHandOn.isMainHandSynced());
        assertTrue(mainHandOn.isEquipmentSlotSynced(EquipmentSlot.MAINHAND));

        HiveSettings partialHotbar = mainHandOn.withInventorySlotSynced(8, false);
        assertTrue(partialHotbar.isHotbarSlotSynced(0));
        assertFalse(partialHotbar.isMainHandSynced(), "Main-hand sync requires all nine hotbar slots");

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

        HiveSettings masked = HiveSettings.defaults()
            .withInventorySlotSynced(9, false)
            .withInventorySlotSynced(35, false)
            .withInventorySlotSynced(0, false);
        assertFalse(masked.isInventorySlotSynced(0));
        assertTrue(masked.isInventorySlotSynced(1));
        assertFalse(masked.isInventorySlotSynced(9));
        assertTrue(masked.isInventorySlotSynced(10));
        assertFalse(masked.isInventorySlotSynced(35));
        assertEquals(33, masked.syncedInventorySlotCount());

        HiveSettings hotbarOff = masked.withHotbarSynced(false);
        for (int i = 0; i < HiveMindConfig.HOTBAR_SLOT_COUNT; i++) {
            assertFalse(hotbarOff.isInventorySlotSynced(i));
        }
        assertFalse(hotbarOff.isHotbarSlotSynced(1));
        assertFalse(hotbarOff.isMainHandSynced());

        HiveSettings mainOff = hotbarOff.withMainInventorySynced(false);
        assertEquals(0L, mainOff.syncedInventorySlotsMask());
        assertEquals("none", HiveSettings.formatSlotMask(0L));
        assertEquals("0-35", HiveSettings.formatSlotMask(HiveMindConfig.ALL_INVENTORY_SLOTS_MASK));
        assertEquals("0-8", HiveSettings.formatSlotMask(HiveMindConfig.HOTBAR_SLOT_MASK));
        assertEquals("9-35", HiveSettings.formatSlotMask(HiveMindConfig.MAIN_INVENTORY_SLOT_MASK));

        long parsedRange = HiveSettings.parseSlotMask("0-3,9-17,35");
        assertEquals("0-3,9-17,35", HiveSettings.formatSlotMask(parsedRange));
        assertEquals(HiveMindConfig.ALL_INVENTORY_SLOTS_MASK, HiveSettings.parseSlotMask("all"));
        assertEquals(0L, HiveSettings.parseSlotMask("none"));
        assertEquals(HiveMindConfig.HOTBAR_SLOT_MASK, HiveSettings.parseSlotMask("hotbar"));
        assertEquals(HiveMindConfig.MAIN_INVENTORY_SLOT_MASK, HiveSettings.parseSlotMask("main"));
        assertEquals(0x205L, HiveSettings.parseSlotMask("0x205"));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> HiveSettings.parseSlotMask("36"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> HiveSettings.parseSlotMask("5-2"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> HiveSettings.parseSlotMask("invalid"));
    }

    /**
     * BL-022.04: values equal to the codec default must still be written, so a later default change cannot
     * silently rewrite saved per-Hive settings.
     */
    @Test
    void codecWritesDefaultValuedFieldsExplicitly() {
        com.google.gson.JsonObject encoded = HiveSettings.CODEC
            .encodeStart(com.mojang.serialization.JsonOps.INSTANCE, HiveSettings.defaults())
            .getOrThrow()
            .getAsJsonObject();
        assertTrue(encoded.has("slots") && encoded.has("combat_death") && encoded.has("progression_audio"),
            "Default-valued groups must be written");
        assertTrue(encoded.has("shared_storage") && encoded.has("invite_permission"), "Default-valued top-level fields must be written");
        com.google.gson.JsonObject slots = encoded.getAsJsonObject("slots");
        assertTrue(slots.has("sync_main_hand") && slots.has("sync_off_hand"), "Default-valued slot flags must be written");
        assertFalse(slots.get("sync_off_hand").getAsBoolean());

        HiveSettings decoded = HiveSettings.CODEC
            .parse(com.mojang.serialization.JsonOps.INSTANCE, encoded)
            .getOrThrow();
        assertEquals(HiveSettings.defaults(), decoded);

        // Missing fields still fall back to the defaults on read.
        HiveSettings fromEmpty = HiveSettings.CODEC
            .parse(com.mojang.serialization.JsonOps.INSTANCE, new com.google.gson.JsonObject())
            .getOrThrow();
        assertEquals(HiveSettings.defaults(), fromEmpty);
    }
}
