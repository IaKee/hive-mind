package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.network.HiveMindCreateHivePayload;
import net.iakee.hivemind.network.HiveMindHiveActionPayload;
import net.iakee.hivemind.network.HiveMindJoinHivePayload;
import net.iakee.hivemind.network.HiveMindUpdateHiveMetaPayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.iakee.hivemind.network.HiveMindUpdateVisitorToastsPayload;
import net.iakee.hivemind.network.HiveMindUpdateWorldHiveConfigPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.net.URI;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;

/**
 * Client-side dispatch helpers for Hive Management UI actions and Ko-fi support link.
 */
@Environment(EnvType.CLIENT)
public final class ClientHiveActions {
    public static final URI KOFI_URI = URI.create("https://ko-fi.com/iakee");

    private ClientHiveActions() {
    }

    public static Screen createPrimaryHiveScreen(@Nullable Screen parent) {
        Class<? extends Screen> screenClass = (!ClientHiveState.isInHive() || ClientHiveState.isWorldDefault())
            ? net.iakee.hivemind.client.gui.HiveMindGroupListScreen.class
            : net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen.class;
        return DevUiHotReload.createScreen(screenClass, parent);
    }

    public static void openPrimaryHiveScreen(Minecraft minecraft, @Nullable Screen parent) {
        if (minecraft == null) {
            return;
        }
        if (!ClientHiveState.isSynced()) {
            if (minecraft.player != null) {
                minecraft.player.sendSystemMessage(
                    Component.translatable("hivemind.settings.server_unsynced_notice").withStyle(ChatFormatting.YELLOW)
                );
            }
            return;
        }
        Screen effectiveParent = parent;
        Screen unwrapped = DevUiHotReload.unwrapDelegate(parent);
        if (unwrapped != null && isSettingsScreen(unwrapped)) {
            Screen settingsParent = DevUiHotReload.unwrapDelegate(readLastScreen(unwrapped));
            if (settingsParent != null && isHiveManagementScreen(settingsParent)) {
                effectiveParent = resolveExternalRoot(settingsParent);
            }
        }
        minecraft.gui.setScreen(createPrimaryHiveScreen(effectiveParent));
    }

    public static void openSharingRulesScreen(@Nullable Minecraft minecraft, @Nullable Screen fromScreen) {
        if (minecraft == null) {
            return;
        }
        Screen unwrapped = DevUiHotReload.unwrapDelegate(fromScreen);
        Screen targetLastScreen = fromScreen;
        if (unwrapped != null && isHiveManagementScreen(unwrapped)) {
            Screen hiveParent = DevUiHotReload.unwrapDelegate(readParentScreen(unwrapped));
            if (hiveParent != null && isSettingsScreen(hiveParent)) {
                targetLastScreen = resolveExternalRoot(hiveParent);
            }
        }
        minecraft.gui.setScreen(DevUiHotReload.createSettingsScreen(targetLastScreen, minecraft.options));
    }

    public static void openInventorySlotsScreen(
        @Nullable Minecraft minecraft,
        @Nullable Screen parent,
        @Nullable String targetHiveId,
        @Nullable String targetHiveDisplayName,
        @Nullable HiveSettings initialSettings
    ) {
        if (minecraft == null) {
            return;
        }
        minecraft.gui.setScreen(
            DevUiHotReload.createInventorySlotsScreen(parent, targetHiveId, targetHiveDisplayName, initialSettings)
        );
    }

    private static @Nullable Screen resolveExternalRoot(@Nullable Screen screen) {
        Screen cursor = DevUiHotReload.unwrapDelegate(screen);
        Set<Screen> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        while (cursor != null && visited.add(cursor)) {
            if (isHiveManagementScreen(cursor)) {
                cursor = DevUiHotReload.unwrapDelegate(readParentScreen(cursor));
                continue;
            }
            if (isSettingsScreen(cursor)) {
                cursor = DevUiHotReload.unwrapDelegate(readLastScreen(cursor));
                continue;
            }
            return cursor;
        }
        return null;
    }

    private static boolean isHiveManagementScreen(@Nullable Screen screen) {
        if (screen == null) {
            return false;
        }
        return screen instanceof net.iakee.hivemind.client.gui.HiveMindScreenBase
            || screen.getClass().getName().startsWith("net.iakee.hivemind.client.gui.");
    }

    private static boolean isSettingsScreen(@Nullable Screen screen) {
        if (screen == null) {
            return false;
        }
        return screen instanceof HiveMindSettingsScreen
            || HiveMindSettingsScreen.class.getName().equals(screen.getClass().getName());
    }

    private static @Nullable Screen readParentScreen(Screen screen) {
        if (screen instanceof net.iakee.hivemind.client.gui.HiveMindScreenBase base) {
            return base.getParentScreen();
        }
        return readScreenField(screen, "parent");
    }

    private static @Nullable Screen readLastScreen(Screen screen) {
        if (screen instanceof HiveMindSettingsScreen settings) {
            return settings.getLastScreen();
        }
        return readScreenField(screen, "lastScreen");
    }

    private static @Nullable Screen readScreenField(Object instance, String fieldName) {
        Class<?> cls = instance.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(instance);
                return val instanceof Screen s ? s : null;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    public static net.minecraft.client.gui.components.Button createKofiButton(Screen screen, int x, int y, int width, int height) {
        return net.minecraft.client.gui.components.Button.builder(
                net.minecraft.network.chat.Component.translatable("hivemind.settings.kofi"),
                ConfirmLinkScreen.confirmLink(screen, KOFI_URI)
            )
            .bounds(x, y, width, height)
            .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                net.minecraft.network.chat.Component.translatable("hivemind.settings.kofi.tooltip")
            ))
            .build();
    }

    /**
     * Opens a standardized {@link ConfirmScreen} returning to {@code returnTo} and running
     * {@code onConfirmed} only when the player confirms.
     */
    public static void confirmAction(
        @Nullable Minecraft minecraft,
        @Nullable Screen returnTo,
        Component title,
        Component message,
        Runnable onConfirmed
    ) {
        if (minecraft == null) {
            return;
        }
        minecraft.gui.setScreen(new ConfirmScreen(
            confirmed -> {
                minecraft.gui.setScreen(returnTo);
                if (confirmed) {
                    onConfirmed.run();
                }
            },
            title,
            message
        ));
    }

    /**
     * Runs a departure action (leave, create, join or accept another Hive). When the local player is the last
     * member of the current Hive, that departure deletes the Hive's shared state, so a confirmation is shown first.
     * {@code returnTo} is reopened before the action runs, so the action may navigate further.
     */
    public static void runDeparture(@Nullable Minecraft minecraft, @Nullable Screen returnTo, Runnable action) {
        if (minecraft == null || !ClientHiveState.isDepartureDeletingHive()) {
            action.run();
            return;
        }
        confirmAction(
            minecraft,
            returnTo,
            Component.translatable("hivemind.gui.confirm.last_member.title", ClientHiveState.getCurrentHiveDisplayName()),
            Component.translatable("hivemind.gui.confirm.last_member.message"),
            action
        );
    }

    /**
     * Confirms leaving the active Hive, warning before solo item/XP wipe+respawn or last-member Hive deletion.
     */
    public static void confirmLeave(@Nullable Minecraft minecraft, @Nullable Screen returnTo) {
        String displayName = ClientHiveState.getCurrentHiveDisplayName();
        boolean leaveToSolo = ClientHiveState.isAllowNoHive();
        boolean deletesHive = ClientHiveState.isDepartureDeletingHive();
        if (leaveToSolo) {
            String messageKey = deletesHive
                ? "hivemind.gui.confirm.leave_solo_last_member.message"
                : "hivemind.gui.confirm.leave_solo.message";
            confirmAction(
                minecraft,
                returnTo,
                Component.translatable("hivemind.gui.confirm.leave_solo.title", displayName),
                Component.translatable(messageKey, displayName),
                ClientHiveActions::leaveHive
            );
            return;
        }
        if (deletesHive) {
            runDeparture(minecraft, returnTo, ClientHiveActions::leaveHive);
            return;
        }
        confirmAction(
            minecraft,
            returnTo,
            Component.translatable("hivemind.gui.confirm.leave.title", displayName),
            Component.translatable("hivemind.gui.confirm.leave.message", displayName),
            ClientHiveActions::leaveHive
        );
    }

    /**
     * Confirms kicking a member back to the default 'world' Hive.
     */
    public static void confirmKick(
        @Nullable Minecraft minecraft,
        @Nullable Screen returnTo,
        UUID memberUuid,
        String memberName,
        String hiveDisplayName
    ) {
        confirmAction(
            minecraft,
            returnTo,
            Component.translatable("hivemind.gui.confirm.kick.title", memberName),
            Component.translatable("hivemind.gui.confirm.kick.message", memberName, hiveDisplayName),
            () -> kickMember(memberUuid)
        );
    }

    /**
     * Confirms transferring irreversible Hive leadership to another member.
     */
    public static void confirmPromote(
        @Nullable Minecraft minecraft,
        @Nullable Screen returnTo,
        UUID memberUuid,
        String memberName,
        String hiveDisplayName
    ) {
        confirmAction(
            minecraft,
            returnTo,
            Component.translatable("hivemind.gui.confirm.promote.title", memberName),
            Component.translatable("hivemind.gui.confirm.promote.message", memberName, hiveDisplayName),
            () -> promoteLeader(memberUuid)
        );
    }

    /**
     * Asks for confirmation before disbanding, since it deletes the Hive's shared state for every member.
     */
    public static void confirmDisband(@Nullable Minecraft minecraft, @Nullable Screen returnTo, String hiveId, String displayName) {
        confirmAction(
            minecraft,
            returnTo,
            Component.translatable("hivemind.gui.confirm.disband.title", displayName),
            Component.translatable("hivemind.gui.confirm.disband.message"),
            () -> disbandHive(hiveId)
        );
    }

    public static void createHive(String name, HivePrivacyMode privacyMode, String password) {
        if (ClientPlayNetworking.canSend(HiveMindCreateHivePayload.TYPE)) {
            ClientPlayNetworking.send(new HiveMindCreateHivePayload(name, privacyMode, password));
        }
    }

    public static void joinHive(String hiveId, String password) {
        if (ClientPlayNetworking.canSend(HiveMindJoinHivePayload.TYPE)) {
            ClientPlayNetworking.send(new HiveMindJoinHivePayload(hiveId, password));
        }
    }

    public static void leaveHive() {
        sendAction(HiveMindHiveActionPayload.Action.LEAVE, null, "");
    }

    public static void acceptInvite(String hiveId) {
        sendAction(HiveMindHiveActionPayload.Action.ACCEPT_INVITE, null, hiveId);
    }

    public static void declineInvite(String hiveId) {
        sendAction(HiveMindHiveActionPayload.Action.DECLINE_INVITE, null, hiveId);
    }

    public static void invitePlayer(UUID playerUuid) {
        sendAction(HiveMindHiveActionPayload.Action.INVITE_PLAYER, playerUuid, "");
    }

    public static void kickMember(UUID memberUuid) {
        sendAction(HiveMindHiveActionPayload.Action.KICK_MEMBER, memberUuid, "");
    }

    public static void promoteLeader(UUID memberUuid) {
        sendAction(HiveMindHiveActionPayload.Action.PROMOTE_LEADER, memberUuid, "");
    }

    public static void disbandHive(String hiveId) {
        sendAction(HiveMindHiveActionPayload.Action.DISBAND, null, hiveId);
    }

    public static void requestJoin(String hiveId) {
        sendAction(HiveMindHiveActionPayload.Action.REQUEST_JOIN, null, hiveId);
    }

    public static void approveJoinRequest(UUID requesterUuid) {
        sendAction(HiveMindHiveActionPayload.Action.APPROVE_JOIN_REQUEST, requesterUuid, "");
    }

    public static void denyJoinRequest(UUID requesterUuid) {
        sendAction(HiveMindHiveActionPayload.Action.DENY_JOIN_REQUEST, requesterUuid, "");
    }

    public static void updateHiveMeta(String hiveId, HivePrivacyMode mode, boolean changePassword, String newPassword) {
        if (ClientPlayNetworking.canSend(HiveMindUpdateHiveMetaPayload.TYPE)) {
            ClientPlayNetworking.send(new HiveMindUpdateHiveMetaPayload(hiveId, mode, changePassword, newPassword));
        }
    }

    public static void updateHiveSettings(String targetHiveId, HiveSettings settings) {
        sendSettingsUpdate(new HiveMindUpdateSettingsPayload(targetHiveId, settings));
    }

    public static void resetHiveSettings(String targetHiveId) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.resetDefaults(targetHiveId));
    }

    public static void updateHiveBooleanSetting(String targetHiveId, String key, boolean value) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.booleanDelta(targetHiveId, key, value));
    }

    public static void updateHiveIntSetting(String targetHiveId, String key, int value) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.intDelta(targetHiveId, key, value));
    }

    public static void updateHiveFloatSetting(String targetHiveId, String key, float value) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.floatDelta(targetHiveId, key, value));
    }

    public static void updateHiveMobSoundFilter(String targetHiveId, HiveMindConfig.MobSoundFilter filter) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.mobSoundFilterDelta(targetHiveId, filter));
    }

    public static void updateHiveScalingMode(
        String targetHiveId,
        String key,
        HiveMindConfig.MultiMemberScalingMode mode
    ) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.scalingModeDelta(targetHiveId, key, mode));
    }

    public static void updateHiveInvitePermission(String targetHiveId, HiveInvitePermission permission) {
        sendSettingsUpdate(HiveMindUpdateSettingsPayload.invitePermissionDelta(targetHiveId, permission));
    }

    public static void updateWorldHiveConfig(
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive
    ) {
        if (ClientPlayNetworking.canSend(HiveMindUpdateWorldHiveConfigPayload.TYPE)) {
            ClientPlayNetworking.send(
                new HiveMindUpdateWorldHiveConfigPayload(
                    ClientHiveState.isVisitorTutorialToastsEnabled(),
                    defaultHiveName,
                    defaultHiveJoinMode,
                    defaultHiveMembers,
                    allowNoHive
                )
            );
        }
    }

    public static void updateVisitorTutorialToasts(boolean enabled) {
        if (ClientPlayNetworking.canSend(HiveMindUpdateVisitorToastsPayload.TYPE)) {
            ClientPlayNetworking.send(new HiveMindUpdateVisitorToastsPayload(enabled));
        }
    }

    public static void sendSettingsUpdate(HiveMindUpdateSettingsPayload payload) {
        if (ClientPlayNetworking.canSend(HiveMindUpdateSettingsPayload.TYPE)) {
            ClientPlayNetworking.send(payload);
        }
    }

    private static void sendAction(HiveMindHiveActionPayload.Action action, @Nullable UUID targetUuid, String targetHiveId) {
        if (ClientPlayNetworking.canSend(HiveMindHiveActionPayload.TYPE)) {
            ClientPlayNetworking.send(new HiveMindHiveActionPayload(action, targetUuid, targetHiveId));
        }
    }
}
