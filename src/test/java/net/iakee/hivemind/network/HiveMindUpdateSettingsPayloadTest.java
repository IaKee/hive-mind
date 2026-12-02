package net.iakee.hivemind.network;

import io.netty.buffer.Unpooled;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveMindUpdateSettingsPayloadTest {
    @Test
    void deltaPayloadsRoundTripAndMergeWithoutOverwritingConcurrentEdits() {
        HiveMindUpdateSettingsPayload hotbarOff = roundTrip(
            HiveMindUpdateSettingsPayload.booleanDelta("world", HiveMindConfig.KEY_SYNC_HOTBAR, false)
        );
        HiveMindUpdateSettingsPayload effectsOff = roundTrip(
            HiveMindUpdateSettingsPayload.booleanDelta("world", HiveMindConfig.KEY_SYNC_EFFECTS, false)
        );
        HiveMindUpdateSettingsPayload affinity50 = roundTrip(
            HiveMindUpdateSettingsPayload.intDelta("world", HiveMindConfig.KEY_AFFINITY, 50)
        );
        HiveMindUpdateSettingsPayload hunger2x = roundTrip(
            HiveMindUpdateSettingsPayload.floatDelta("world", HiveMindConfig.KEY_HUNGER_WEIGHT, 2.5F)
        );
        HiveMindUpdateSettingsPayload filterHostile = roundTrip(
            HiveMindUpdateSettingsPayload.mobSoundFilterDelta("world", HiveMindConfig.MobSoundFilter.HOSTILE)
        );
        HiveMindUpdateSettingsPayload lavaShared = roundTrip(
            HiveMindUpdateSettingsPayload.scalingModeDelta(
                "world",
                HiveMindConfig.KEY_LAVA_DAMAGE_MODE,
                HiveMindConfig.MultiMemberScalingMode.MULTIPLICATIVE
            )
        );
        HiveMindUpdateSettingsPayload sharedStorageOn = roundTrip(
            HiveMindUpdateSettingsPayload.booleanDelta("world", HiveMindConfig.KEY_SHARED_STORAGE, true)
        );

        HiveSettings state = HiveSettings.defaults();
        state = hotbarOff.applyTo(state);
        state = effectsOff.applyTo(state);
        state = affinity50.applyTo(state);
        state = hunger2x.applyTo(state);
        state = filterHostile.applyTo(state);
        state = lavaShared.applyTo(state);
        state = sharedStorageOn.applyTo(state);

        assertFalse(state.syncHotbar());
        assertFalse(state.syncEffects());
        assertEquals(50, state.affinity());
        assertEquals(2.5F, state.hungerWeight(), 1.0E-5F);
        assertEquals(HiveMindConfig.MobSoundFilter.HOSTILE, state.sharedMobSoundFilter());
        assertEquals(HiveMindConfig.MultiMemberScalingMode.MULTIPLICATIVE, state.lavaDamageMode());
        assertTrue(state.sharedStorage());
        // Unrelated settings remain untouched.
        assertTrue(state.syncAdvancements());
        assertTrue(state.syncHelmet());

        HiveMindUpdateSettingsPayload reset = roundTrip(HiveMindUpdateSettingsPayload.resetDefaults("world"));
        assertEquals(HiveSettings.defaults(), reset.applyTo(state));
        assertFalse(reset.applyTo(state).sharedStorage());
    }

    @Test
    void sharedStoragePayloadRoundTripsAndClipsLongNames() {
        java.util.UUID openerId = java.util.UUID.randomUUID();
        String longName = "A".repeat(120);
        HiveMindSharedStoragePayload payload = HiveMindSharedStoragePayload.opened(7, openerId, longName);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindSharedStoragePayload.STREAM_CODEC.encode(buf, payload);
        HiveMindSharedStoragePayload decoded = HiveMindSharedStoragePayload.STREAM_CODEC.decode(buf);
        assertEquals(7, decoded.containerId());
        assertEquals(openerId, decoded.openerUuid());
        assertEquals(HiveMindStateSyncPayload.MAX_TEXT_LENGTH, decoded.openerName().length());
        assertTrue(decoded.active());

        HiveMindSharedStoragePayload closed = HiveMindSharedStoragePayload.closed(7);
        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindSharedStoragePayload.STREAM_CODEC.encode(buf2, closed);
        HiveMindSharedStoragePayload decodedClosed = HiveMindSharedStoragePayload.STREAM_CODEC.decode(buf2);
        assertEquals(7, decodedClosed.containerId());
        assertFalse(decodedClosed.active());
    }

    @Test
    void visitorToastsPayloadRoundTrips() {
        HiveMindUpdateVisitorToastsPayload off = new HiveMindUpdateVisitorToastsPayload(false);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindUpdateVisitorToastsPayload.STREAM_CODEC.encode(buf, off);
        HiveMindUpdateVisitorToastsPayload decoded = HiveMindUpdateVisitorToastsPayload.STREAM_CODEC.decode(buf);
        assertFalse(decoded.enabled());
    }

    @Test
    void invitePermissionAndWorldHiveConfigPayloadsRoundTrip() {
        HiveMindUpdateSettingsPayload permDelta = roundTrip(
            HiveMindUpdateSettingsPayload.invitePermissionDelta(
                "team:Alpha",
                net.iakee.hivemind.config.HiveInvitePermission.ADMIN_ONLY
            )
        );
        HiveSettings updated = permDelta.applyTo(HiveSettings.defaults());
        assertEquals(net.iakee.hivemind.config.HiveInvitePermission.ADMIN_ONLY, updated.invitePermission());

        HiveMindUpdateWorldHiveConfigPayload worldCfg = new HiveMindUpdateWorldHiveConfigPayload(
            false,
            "SpawnHive",
            net.iakee.hivemind.config.DefaultHiveJoinMode.SELECTED,
            "Alex, Steve",
            true
        );
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindUpdateWorldHiveConfigPayload.STREAM_CODEC.encode(buf, worldCfg);
        HiveMindUpdateWorldHiveConfigPayload decodedCfg = HiveMindUpdateWorldHiveConfigPayload.STREAM_CODEC.decode(buf);
        assertFalse(decodedCfg.visitorTutorialToasts());
        assertEquals("SpawnHive", decodedCfg.defaultHiveName());
        assertEquals(net.iakee.hivemind.config.DefaultHiveJoinMode.SELECTED, decodedCfg.defaultHiveJoinMode());
        assertEquals("Alex, Steve", decodedCfg.defaultHiveMembers());
        assertTrue(decodedCfg.allowNoHive());
        assertEquals(HiveMindUpdateWorldHiveConfigPayload.ALL_FIELDS, decodedCfg.changedFields());

        long customMask = net.iakee.hivemind.config.HiveSettings.parseSlotMask("0-4,18-26");
        net.iakee.hivemind.config.HiveMindConfig.SlotSyncState slotState = new net.iakee.hivemind.config.HiveMindConfig.SlotSyncState(
            customMask, false, true, true, false, true, false
        );
        HiveMindUpdateSettingsPayload slotSyncPayload = HiveMindUpdateSettingsPayload.slotSyncDelta("custom-1", slotState);
        HiveMindUpdateSettingsPayload decodedSlotSync = roundTrip(slotSyncPayload);
        assertEquals(HiveMindUpdateSettingsPayload.Operation.SET_SLOT_SYNC, decodedSlotSync.operation());
        assertEquals("custom-1", decodedSlotSync.targetHiveId());
        assertEquals(customMask, decodedSlotSync.settings().syncedInventorySlotsMask());
        assertTrue(decodedSlotSync.settings().syncHelmet());
        assertFalse(decodedSlotSync.settings().syncChestplate());

        net.iakee.hivemind.config.HiveSettings targetSettings = net.iakee.hivemind.config.HiveSettings.defaults();
        net.iakee.hivemind.config.HiveSettings merged = decodedSlotSync.applyTo(targetSettings);
        assertEquals(customMask, merged.syncedInventorySlotsMask());
        assertFalse(merged.syncMainHand());
        assertTrue(merged.syncHelmet());
        assertFalse(merged.syncChestplate());

        HiveMindConfig.SlotSyncState baseline = HiveMindConfig.SlotSyncState.DEFAULTS;
        HiveMindConfig.SlotSyncState editorDraft = baseline
            .withInventorySlotSynced(0, false)
            .withSetting(HiveMindConfig.KEY_SYNC_HELMET, false);
        HiveMindUpdateSettingsPayload concurrentDelta = roundTrip(
            HiveMindUpdateSettingsPayload.slotSyncDelta("custom-1", baseline, editorDraft)
        );
        assertEquals(1L, concurrentDelta.changedInventorySlotsMask());
        assertEquals(HiveMindUpdateSettingsPayload.SLOT_HELMET, concurrentDelta.changedEquipmentMask());

        HiveSettings concurrentlyUpdated = HiveSettings.defaults()
            .withInventorySlotSynced(1, false)
            .withBooleanSetting(HiveMindConfig.KEY_SYNC_OFF_HAND, true);
        HiveSettings concurrentlyMerged = concurrentDelta.applyTo(concurrentlyUpdated);
        assertFalse(concurrentlyMerged.slotSyncState().isInventorySlotSynced(0));
        assertFalse(concurrentlyMerged.slotSyncState().isInventorySlotSynced(1));
        assertTrue(concurrentlyMerged.syncOffHand());
        assertFalse(concurrentlyMerged.syncHelmet());

        HiveMindUpdateWorldHiveConfigPayload nameOnly = new HiveMindUpdateWorldHiveConfigPayload(
            true,
            "ConcurrentName",
            net.iakee.hivemind.config.DefaultHiveJoinMode.EVERYONE,
            "stale-member",
            false,
            true,
            HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_NAME
        );
        FriendlyByteBuf nameOnlyBuf = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindUpdateWorldHiveConfigPayload.STREAM_CODEC.encode(nameOnlyBuf, nameOnly);
        HiveMindUpdateWorldHiveConfigPayload decodedNameOnly =
            HiveMindUpdateWorldHiveConfigPayload.STREAM_CODEC.decode(nameOnlyBuf);
        assertEquals(HiveMindUpdateWorldHiveConfigPayload.DEFAULT_HIVE_NAME, decodedNameOnly.changedFields());
        assertEquals("ConcurrentName", decodedNameOnly.defaultHiveName());

        net.iakee.hivemind.network.HiveMindOpenSlotGridPayload openGridPayload =
            new net.iakee.hivemind.network.HiveMindOpenSlotGridPayload("custom-1", "Builders", merged);
        FriendlyByteBuf gridBuf = new FriendlyByteBuf(Unpooled.buffer());
        net.iakee.hivemind.network.HiveMindOpenSlotGridPayload.STREAM_CODEC.encode(gridBuf, openGridPayload);
        net.iakee.hivemind.network.HiveMindOpenSlotGridPayload decodedGrid =
            net.iakee.hivemind.network.HiveMindOpenSlotGridPayload.STREAM_CODEC.decode(gridBuf);
        assertEquals("custom-1", decodedGrid.targetHiveId());
        assertEquals("Builders", decodedGrid.targetHiveDisplayName());
        assertEquals(customMask, decodedGrid.settings().syncedInventorySlotsMask());
    }

    private static HiveMindUpdateSettingsPayload roundTrip(HiveMindUpdateSettingsPayload payload) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindUpdateSettingsPayload.STREAM_CODEC.encode(buf, payload);
        return HiveMindUpdateSettingsPayload.STREAM_CODEC.decode(buf);
    }
}
