package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.network.HiveMindCreateHivePayload;
import net.iakee.hivemind.network.HiveMindHiveActionPayload;
import net.iakee.hivemind.network.HiveMindJoinHivePayload;
import net.iakee.hivemind.network.HiveMindUpdateHiveMetaPayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.iakee.hivemind.network.HiveMindUpdateVisitorToastsPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.net.URI;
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
        if (ClientHiveState.isWorldDefault()) {
            return new net.iakee.hivemind.client.gui.HiveMindGroupListScreen(parent);
        }
        return new net.iakee.hivemind.client.gui.HiveMindActiveGroupScreen(parent);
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
        minecraft.gui.setScreen(createPrimaryHiveScreen(parent));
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
     * Confirms leaving the active Hive, showing the destructive last-member warning when applicable.
     */
    public static void confirmLeave(@Nullable Minecraft minecraft, @Nullable Screen returnTo) {
        if (ClientHiveState.isDepartureDeletingHive()) {
            runDeparture(minecraft, returnTo, ClientHiveActions::leaveHive);
            return;
        }
        String displayName = ClientHiveState.getCurrentHiveDisplayName();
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
