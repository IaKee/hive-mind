package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Client-side cache of the active Hive Mind state, hive roster, invitations,
 * leader authority, and per-hive effective settings.
 */
@Environment(EnvType.CLIENT)
public final class ClientHiveState {
    private static volatile @Nullable HiveMindStateSyncPayload state = null;
    private static volatile @Nullable Runnable changeListener = null;

    private ClientHiveState() {
    }

    public static void update(HiveMindStateSyncPayload payload) {
        state = payload;
        Runnable listener = changeListener;
        if (listener != null) {
            listener.run();
        }
    }

    public static void setChangeListener(@Nullable Runnable listener) {
        changeListener = listener;
    }

    public static void reset() {
        state = null;
        changeListener = null;
    }

    public static boolean isSynced() {
        return state != null;
    }

    public static @Nullable HiveMindStateSyncPayload getState() {
        return state;
    }

    public static boolean isInWorld(Minecraft minecraft) {
        return minecraft != null && minecraft.level != null;
    }

    public static boolean isMultiplayerSession(Minecraft minecraft) {
        return minecraft != null && minecraft.level != null && minecraft.getSingleplayerServer() == null;
    }

    public static boolean isServerAdmin() {
        HiveMindStateSyncPayload s = state;
        return s != null && s.isServerAdmin();
    }

    public static boolean isCurrentHiveLeader() {
        HiveMindStateSyncPayload s = state;
        return s != null && s.isCurrentHiveLeader();
    }

    public static boolean isWorldDefault() {
        HiveMindStateSyncPayload s = state;
        return s == null || s.isWorldDefault();
    }

    public static boolean canEditSyncedSettings() {
        HiveMindStateSyncPayload s = state;
        return s != null && s.canEditCurrentHiveSettings();
    }

    public static boolean canEditCurrentHiveSettings(@Nullable Minecraft minecraft) {
        if (minecraft == null) {
            return canEditSyncedSettings();
        }
        if (minecraft.level == null || minecraft.getSingleplayerServer() != null) {
            return true;
        }
        return canEditSyncedSettings();
    }

    public static boolean canManageCurrentCustomHive(Minecraft minecraft) {
        HiveMindStateSyncPayload s = state;
        if (s == null || s.isWorldDefault()) {
            return false;
        }
        if (minecraft != null && minecraft.getSingleplayerServer() != null) {
            return true;
        }
        return s.isCurrentHiveLeader() || s.isServerAdmin();
    }

    /**
     * False while the player sits on an admin-assigned vanilla {@code /team}; only Host/OP may move them out.
     */
    public static boolean canLeaveCurrentHive() {
        HiveMindStateSyncPayload s = state;
        return s == null || s.isWorldDefault() || s.currentHiveManaged() || s.isServerAdmin();
    }

    /**
     * True when the local player is the last member of the current custom Hive, so leaving it (or creating,
     * joining or accepting another Hive) permanently deletes its shared inventory and progression.
     */
    public static boolean isDepartureDeletingHive() {
        HiveMindStateSyncPayload s = state;
        return s != null && !s.isWorldDefault() && s.departureDeletesHive();
    }

    public static boolean isVisitorTutorialToastsEnabled() {
        HiveMindStateSyncPayload s = state;
        return s == null || s.visitorTutorialToasts();
    }

    public static String getCurrentHiveId() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentHiveId() : HiveMindData.DEFAULT_HIVE_ID;
    }

    public static String getCurrentHiveDisplayName() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentHiveDisplayName() : "world";
    }

    public static @Nullable UUID getCurrentLeaderUuid() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentLeaderUuid() : null;
    }

    public static String getCurrentLeaderName() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentLeaderName() : "";
    }

    public static HivePrivacyMode getCurrentPrivacyMode() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentPrivacyMode() : HivePrivacyMode.OPEN;
    }

    public static HiveSettings getCurrentHiveSettings() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentHiveSettings() : HiveSettings.defaults();
    }

    public static List<HiveMindStateSyncPayload.MemberSummary> getCurrentMembers() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.currentMembers() : List.of();
    }

    public static List<HiveMindStateSyncPayload.HiveSummary> getHives() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.hives() : List.of();
    }

    public static List<HiveMindStateSyncPayload.InviteSummary> getPendingInvites() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.pendingInvites() : List.of();
    }

    public static List<HiveMindStateSyncPayload.PlayerSummary> getInvitablePlayers() {
        HiveMindStateSyncPayload s = state;
        return s != null ? s.invitablePlayers() : List.of();
    }
}
