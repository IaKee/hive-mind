package net.iakee.hivemind.client;

import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindAirFeedPayload;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindFoodFeedPayload;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHudFeedStateTest {
    @BeforeEach
    @AfterEach
    void resetFeedState() {
        ClientHudFeedState.reset();
    }

    @Test
    void invalidPayloadsAreIgnored() {
        ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("", DamageIconType.MELEE, 4.0F));
        ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Alice", DamageIconType.MELEE, 0.0F));
        ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Alice", DamageIconType.MELEE, -2.0F));
        ClientHudFeedState.pushFood(new HiveMindFoodFeedPayload("Alice", ItemStack.EMPTY, 4));
        ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("", 2));
        ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("Alice", 0));
        ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("Alice", -1));

        assertTrue(ClientHudFeedState.snapshotDamageEntries(false).isEmpty());
        assertTrue(ClientHudFeedState.snapshotRightEntries(false).isEmpty());
    }

    @Test
    void pushDamageOrdersNewestFirstAndCapsOverflowEntriesForExit() {
        for (int i = 1; i <= 6; i++) {
            ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Player" + i, DamageIconType.LAVA, (float) i));
        }

        List<ClientHudFeedState.DamageEntry> entries = ClientHudFeedState.snapshotDamageEntries(true);
        assertEquals(6, entries.size());
        assertEquals("Player6", entries.getFirst().playerName());
        assertEquals(0, entries.getFirst().targetSlot);
        assertEquals("Player1", entries.getLast().playerName());
        assertEquals(5, entries.getLast().targetSlot);
        assertEquals(
            ClientHudFeedState.FADE_IN_MS + ClientHudFeedState.HOLD_MS,
            entries.getLast().ageMs,
            "Overflow entry beyond MAX_VISIBLE_ENTRIES must immediately enter fade-out"
        );
    }

    @Test
    void rightFeedStacksAirEntriesCapsOverflowAndResetsCleanly() {
        for (int i = 1; i <= 6; i++) {
            ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("Diver" + i, i));
        }

        List<ClientHudFeedState.FeedEntry> right = ClientHudFeedState.snapshotRightEntries(true);
        assertEquals(6, right.size());
        ClientHudFeedState.AirEntry newest = assertInstanceOf(ClientHudFeedState.AirEntry.class, right.getFirst());
        assertEquals("Diver6", newest.playerName());
        assertEquals(6, newest.drainedBubbles());
        assertEquals(0, newest.targetSlot);

        ClientHudFeedState.AirEntry overflow = assertInstanceOf(ClientHudFeedState.AirEntry.class, right.getLast());
        assertEquals("Diver1", overflow.playerName());
        assertEquals(5, overflow.targetSlot);
        assertEquals(ClientHudFeedState.FADE_IN_MS + ClientHudFeedState.HOLD_MS, overflow.ageMs);

        ClientHudFeedState.reset();
        assertTrue(ClientHudFeedState.snapshotRightEntries(false).isEmpty());
        assertTrue(ClientHudFeedState.snapshotDamageEntries(false).isEmpty());
    }

    @Test
    void animationAlphaAndVerticalOffsetFollowFadeLifecycle() {
        ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Alice", DamageIconType.FALL, 6.0F));
        ClientHudFeedState.DamageEntry entry = ClientHudFeedState.snapshotDamageEntries(true).getFirst();

        entry.ageMs = 0L;
        assertEquals(0.0F, entry.alpha(), 1.0E-5F);
        assertEquals(2.0F, entry.verticalOffsetPx(12.0F), 1.0E-5F);

        entry.ageMs = ClientHudFeedState.FADE_IN_MS;
        assertEquals(1.0F, entry.alpha(), 1.0E-5F);
        assertEquals(0.0F, entry.verticalOffsetPx(12.0F), 1.0E-5F);

        entry.ageMs = ClientHudFeedState.FADE_IN_MS + ClientHudFeedState.HOLD_MS + ClientHudFeedState.FADE_OUT_MS;
        assertEquals(0.0F, entry.alpha(), 1.0E-5F);
        assertEquals(-7.0F, entry.verticalOffsetPx(12.0F), 1.0E-5F);
    }

    @Test
    void pausedSnapshotsFreezeEntryAgesAcrossBothFeeds() throws InterruptedException {
        ClientHudFeedState.pushDamage(new HiveMindDamageFeedPayload("Alice", DamageIconType.MELEE, 4.0F));
        for (int i = 0; i < 6; i++) {
            ClientHudFeedState.pushAir(new HiveMindAirFeedPayload("Peer" + i, i + 1));
        }

        // Initialize baseline timestamps via unpaused snapshot, then sleep briefly while paused
        var damageInitial = ClientHudFeedState.snapshotDamageEntries(false);
        var rightInitial = ClientHudFeedState.snapshotRightEntries(false);
        assertEquals(1, damageInitial.size());
        assertEquals(6, rightInitial.size());
        long damageAgeBeforePause = damageInitial.getFirst().ageMs;
        long rightAgeBeforePause = rightInitial.getFirst().ageMs;

        Thread.sleep(25L);

        var damagePaused = ClientHudFeedState.snapshotDamageEntries(true);
        var rightPaused = ClientHudFeedState.snapshotRightEntries(true);
        assertEquals(damageAgeBeforePause, damagePaused.getFirst().ageMs,
            "Paused damage snapshot must not advance fade age");
        assertEquals(rightAgeBeforePause, rightPaused.getFirst().ageMs,
            "Paused right-feed snapshot must not advance fade age");
        assertEquals(
            ClientHudFeedState.FADE_IN_MS + ClientHudFeedState.HOLD_MS,
            rightPaused.getLast().ageMs,
            "Overflow entry beyond 5 visible rows must enter fade-out"
        );
    }
}
