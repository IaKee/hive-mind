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

        HiveSettings state = HiveSettings.defaults();
        state = hotbarOff.applyTo(state);
        state = effectsOff.applyTo(state);
        state = affinity50.applyTo(state);
        state = hunger2x.applyTo(state);
        state = filterHostile.applyTo(state);
        state = lavaShared.applyTo(state);

        assertFalse(state.syncHotbar());
        assertFalse(state.syncEffects());
        assertEquals(50, state.affinity());
        assertEquals(2.5F, state.hungerWeight(), 1.0E-5F);
        assertEquals(HiveMindConfig.MobSoundFilter.HOSTILE, state.sharedMobSoundFilter());
        assertEquals(HiveMindConfig.MultiMemberScalingMode.MULTIPLICATIVE, state.lavaDamageMode());
        // Unrelated settings remain untouched.
        assertTrue(state.syncAdvancements());
        assertTrue(state.syncHelmet());

        HiveMindUpdateSettingsPayload reset = roundTrip(HiveMindUpdateSettingsPayload.resetDefaults("world"));
        assertEquals(HiveSettings.defaults(), reset.applyTo(state));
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
