package net.iakee.hivemind.network;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveMindHandshakePayloadTest {
    @Test
    void codecRoundTripPreservesProtocolAndSanitizesVersion() {
        SharedConstants.tryDetectVersion();
        HiveMindHandshakePayload input = new HiveMindHandshakePayload(1, "0.0.1-beta");
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            HiveMindHandshakePayload.STREAM_CODEC.encode(buf, input);
            HiveMindHandshakePayload decoded = HiveMindHandshakePayload.STREAM_CODEC.decode(buf);
            assertEquals(1, decoded.protocolVersion());
            assertEquals("0.0.1-beta", decoded.modVersion());
        } finally {
            buf.release();
        }
    }

    @Test
    void evaluateAcceptsMatchingProtocolAndFlagsDifferentPatchVersion() {
        var exact = HiveMindHandshakePayload.evaluateClientHandshake(
            1,
            "0.0.1-beta",
            true,
            new HiveMindHandshakePayload(1, "0.0.1-beta")
        );
        assertTrue(exact.accepted());
        assertNull(exact.disconnectReason());
        assertFalse(exact.modVersionDiffers());

        var compatiblePatch = HiveMindHandshakePayload.evaluateClientHandshake(
            1,
            "0.0.2-beta",
            true,
            new HiveMindHandshakePayload(1, "0.0.1-beta")
        );
        assertTrue(compatiblePatch.accepted());
        assertNull(compatiblePatch.disconnectReason());
        assertTrue(compatiblePatch.modVersionDiffers());
    }

    @Test
    void evaluateRejectsMissingModOrMismatchedProtocolWithClearReason() {
        var missingMod = HiveMindHandshakePayload.evaluateClientHandshake(1, "0.0.1-beta", false, null);
        assertFalse(missingMod.accepted());
        assertNotNull(missingMod.disconnectReason());
        assertTrue(missingMod.disconnectReason().contains("requires Hive Mind 0.0.1-beta"));

        var mismatch = HiveMindHandshakePayload.evaluateClientHandshake(
            2,
            "0.0.2-beta",
            true,
            new HiveMindHandshakePayload(1, "0.0.1-beta")
        );
        assertFalse(mismatch.accepted());
        assertNotNull(mismatch.disconnectReason());
        assertTrue(mismatch.disconnectReason().contains("protocol mismatch"));
        assertTrue(mismatch.disconnectReason().contains("protocol 2"));
        assertTrue(mismatch.disconnectReason().contains("protocol 1"));
    }
}
