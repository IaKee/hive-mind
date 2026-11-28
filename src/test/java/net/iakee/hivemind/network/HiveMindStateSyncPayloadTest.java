package net.iakee.hivemind.network;

import io.netty.buffer.Unpooled;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveMindStateSyncPayloadTest {
    @Test
    void longVanillaTeamNamesAreClippedInsteadOfFailingToEncode() {
        String longName = "t".repeat(120);
        String longId = HiveMindData.TEAM_HIVE_PREFIX + longName;
        HiveMindStateSyncPayload payload = new HiveMindStateSyncPayload(
            longId,
            longName,
            false,
            null,
            "",
            HivePrivacyMode.OPEN,
            false,
            false,
            false,
            false,
            false,
            true,
            false,
            HiveSettings.defaults(),
            List.of(),
            List.of(new HiveMindStateSyncPayload.HiveSummary(
                longId, longName, HivePrivacyMode.OPEN, "", 1, 1, false, true
            )),
            List.of(),
            List.of()
        );

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        assertDoesNotThrow(() -> HiveMindStateSyncPayload.STREAM_CODEC.encode(buf, payload));
        HiveMindStateSyncPayload decoded = HiveMindStateSyncPayload.STREAM_CODEC.decode(buf);

        assertEquals(HiveMindStateSyncPayload.MAX_TEXT_LENGTH, decoded.currentHiveId().length());
        assertEquals(HiveMindStateSyncPayload.MAX_TEXT_LENGTH, decoded.hives().getFirst().displayName().length());
        assertFalse(decoded.currentHiveManaged());
        assertTrue(decoded.departureDeletesHive());
        assertFalse(decoded.visitorTutorialToasts());
    }

    @Test
    void clipNeverSplitsSurrogatePairs() {
        String text = "a".repeat(HiveMindStateSyncPayload.MAX_TEXT_LENGTH - 1) + "🐝";
        String clipped = HiveMindStateSyncPayload.clip(text);
        assertEquals(HiveMindStateSyncPayload.MAX_TEXT_LENGTH - 1, clipped.length());
        assertFalse(Character.isHighSurrogate(clipped.charAt(clipped.length() - 1)));
        assertEquals("", HiveMindStateSyncPayload.clip(null));
    }
}
