package net.iakee.hivemind.client;

import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHiveStateTest {
    @AfterEach
    void tearDown() {
        ClientHiveState.reset();
    }

    @Test
    void nonLeaderNonAdminCannotEditSharingControls() {
        UUID aliceUuid = UUID.randomUUID();
        HiveMindStateSyncPayload payload = new HiveMindStateSyncPayload(
            HiveMindData.TEAM_HIVE_PREFIX + "Alpha",
            "Alpha",
            false,
            aliceUuid,
            "Alice",
            HivePrivacyMode.PASSWORD,
            true,
            false,
            false,
            false,
            true,
            false,
            false,
            HiveSettings.defaults().withAffinity(50),
            List.of(new HiveMindStateSyncPayload.MemberSummary(aliceUuid, "Alice", true, true)),
            List.of(),
            List.of(),
            List.of()
        );
        ClientHiveState.update(payload);

        assertTrue(ClientHiveState.isSynced());
        assertEquals("Alpha", ClientHiveState.getCurrentHiveDisplayName());
        assertFalse(ClientHiveState.isCurrentHiveLeader());
        assertFalse(ClientHiveState.isServerAdmin());
        assertFalse(ClientHiveState.canEditCurrentHiveSettings(null));
        assertFalse(ClientHiveState.isVisitorTutorialToastsEnabled());
        assertEquals(50, ClientHiveState.getCurrentHiveSettings().affinity());
    }

    @Test
    void leaderReceivesEditablePerHiveAuthority() {
        UUID leaderUuid = UUID.randomUUID();
        HiveMindStateSyncPayload payload = new HiveMindStateSyncPayload(
            HiveMindData.TEAM_HIVE_PREFIX + "Beta",
            "Beta",
            false,
            leaderUuid,
            "Bob",
            HivePrivacyMode.INVITE_ONLY,
            false,
            false,
            true,
            true,
            true,
            false,
            HiveSettings.defaults(),
            List.of(new HiveMindStateSyncPayload.MemberSummary(leaderUuid, "Bob", true, true)),
            List.of(),
            List.of(),
            List.of()
        );
        ClientHiveState.update(payload);

        assertTrue(ClientHiveState.isCurrentHiveLeader());
        assertTrue(ClientHiveState.canManageCurrentCustomHive(null));
    }

    @Test
    void unsyncedInitialStateAndAdminAssignedLeaveLockAreReported() {
        assertFalse(ClientHiveState.isSynced());

        UUID aliceUuid = UUID.randomUUID();
        HiveMindStateSyncPayload unmanaged = new HiveMindStateSyncPayload(
            HiveMindData.TEAM_HIVE_PREFIX + "AdminTeam",
            "AdminTeam",
            false,
            null,
            "",
            HivePrivacyMode.OPEN,
            false,
            false,
            false,
            false,
            false,
            false,
            true,
            HiveSettings.defaults(),
            List.of(new HiveMindStateSyncPayload.MemberSummary(aliceUuid, "Alice", true, false)),
            List.of(),
            List.of(),
            List.of()
        );
        ClientHiveState.update(unmanaged);
        assertTrue(ClientHiveState.isSynced());
        assertFalse(ClientHiveState.canLeaveCurrentHive());
    }
}
