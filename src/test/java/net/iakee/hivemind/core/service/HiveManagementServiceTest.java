package net.iakee.hivemind.core.service;

import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveManagementServiceTest {
    @Test
    void sortMembersPlacesLeaderFirstEvenWhenOfflineAndSortsOnlineBeforeOffline() {
        UUID offlineLeader = UUID.randomUUID();
        UUID onlineBob = UUID.randomUUID();
        UUID onlineAlice = UUID.randomUUID();
        UUID offlineCharlie = UUID.randomUUID();

        List<HiveMindStateSyncPayload.MemberSummary> sorted = HiveManagementService.sortMembers(List.of(
            new HiveMindStateSyncPayload.MemberSummary(offlineCharlie, "Charlie", false, false),
            new HiveMindStateSyncPayload.MemberSummary(onlineBob, "bob", true, false),
            new HiveMindStateSyncPayload.MemberSummary(offlineLeader, "ZedLeader", false, true),
            new HiveMindStateSyncPayload.MemberSummary(onlineAlice, "Alice", true, false)
        ));

        assertEquals(
            List.of("ZedLeader", "Alice", "bob", "Charlie"),
            sorted.stream().map(HiveMindStateSyncPayload.MemberSummary::name).toList()
        );
    }

    @Test
    void inviteRateLimiterEnforcesResendCooldownAndActorBurstWindow() {
        HiveManagementService.InviteRateLimiter limiter = new HiveManagementService.InviteRateLimiter();
        UUID actor = UUID.randomUUID();
        UUID targetA = UUID.randomUUID();
        String hiveId = "team:Alpha";

        assertTrue(limiter.canSendInvite(actor, hiveId, targetA, 100L));
        limiter.recordInvite(actor, hiveId, targetA, 100L);

        // Resending to the same target on the same hive within cooldown is blocked.
        assertFalse(limiter.canSendInvite(actor, hiveId, targetA, 100L + HiveManagementService.INVITE_RESEND_COOLDOWN_TICKS - 1L));
        assertTrue(limiter.canSendInvite(actor, hiveId, targetA, 100L + HiveManagementService.INVITE_RESEND_COOLDOWN_TICKS));

        // Burst limit across distinct targets in the rate window.
        long baseTick = 1_000L;
        for (int i = 0; i < HiveManagementService.MAX_INVITES_PER_WINDOW; i++) {
            UUID target = UUID.randomUUID();
            assertTrue(limiter.canSendInvite(actor, hiveId, target, baseTick + i));
            limiter.recordInvite(actor, hiveId, target, baseTick + i);
        }
        assertFalse(limiter.canSendInvite(actor, hiveId, UUID.randomUUID(), baseTick + 10L));
        assertTrue(limiter.canSendInvite(actor, hiveId, UUID.randomUUID(), baseTick + HiveManagementService.INVITE_RATE_WINDOW_TICKS));
    }
}
