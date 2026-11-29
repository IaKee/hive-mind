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

    private static HiveMindUpdateSettingsPayload roundTrip(HiveMindUpdateSettingsPayload payload) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HiveMindUpdateSettingsPayload.STREAM_CODEC.encode(buf, payload);
        return HiveMindUpdateSettingsPayload.STREAM_CODEC.decode(buf);
    }
}
