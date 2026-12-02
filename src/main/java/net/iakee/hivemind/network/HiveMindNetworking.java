package net.iakee.hivemind.network;

import net.fabricmc.fabric.api.networking.v1.FabricServerConfigurationPacketListenerImpl;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Registers custom payloads and pushes active bond affinity percentages to connected clients.
 */
public final class HiveMindNetworking {
    private static final Set<ServerConfigurationPacketListenerImpl> PENDING_HANDSHAKES =
        Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static boolean registered = false;
    private static @Nullable BiConsumer<ServerPlayer, CustomPacketPayload> testFeedObserver = null;
    private static @Nullable BiConsumer<ServerPlayer, HiveMindStateSyncPayload> testStateSyncObserver = null;

    private HiveMindNetworking() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        PayloadTypeRegistry.clientboundConfiguration().register(HiveMindHandshakePayload.TYPE, HiveMindHandshakePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(HiveMindHandshakePayload.TYPE, HiveMindHandshakePayload.STREAM_CODEC);

        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
            String serverVersion = HiveMindHandshakePayload.currentModVersion();
            if (!ServerConfigurationNetworking.canSend(handler, HiveMindHandshakePayload.TYPE)) {
                String reason = HiveMindHandshakePayload.evaluateClientHandshake(
                    HiveMindHandshakePayload.PROTOCOL_VERSION,
                    serverVersion,
                    false,
                    null
                ).disconnectReason();
                String finalReason = reason != null ? reason : "This server requires Hive Mind.";
                // Queue a blocking task and disconnect on the server thread to avoid closing the channel from Netty IO.
                ((FabricServerConfigurationPacketListenerImpl) handler).addTask(new HiveMindUnsupportedClientTask());
                server.execute(() -> {
                    if (handler.isAcceptingMessages()) {
                        HiveMindMod.LOGGER.warn("Disconnecting client without Hive Mind handshake support: {}", finalReason);
                        handler.disconnect(Component.literal(finalReason));
                    }
                });
                return;
            }
            PENDING_HANDSHAKES.add(handler);
            ((FabricServerConfigurationPacketListenerImpl) handler).addTask(
                new HiveMindHandshakeTask(HiveMindHandshakePayload.PROTOCOL_VERSION, serverVersion)
            );
        });
        ServerConfigurationConnectionEvents.DISCONNECT.register((handler, server) -> PENDING_HANDSHAKES.remove(handler));

        ServerConfigurationNetworking.registerGlobalReceiver(
            HiveMindHandshakePayload.TYPE,
            (payload, context) -> context.server().execute(() -> {
                ServerConfigurationPacketListenerImpl listener = context.packetListener();
                if (!listener.isAcceptingMessages() || !PENDING_HANDSHAKES.remove(listener)) {
                    return;
                }
                String serverVersion = HiveMindHandshakePayload.currentModVersion();
                HiveMindHandshakePayload.HandshakeDecision decision = HiveMindHandshakePayload.evaluateClientHandshake(
                    HiveMindHandshakePayload.PROTOCOL_VERSION,
                    serverVersion,
                    true,
                    payload
                );
                if (!decision.accepted()) {
                    String reason = decision.disconnectReason() != null
                        ? decision.disconnectReason()
                        : "Hive Mind protocol mismatch.";
                    HiveMindMod.LOGGER.warn("Rejecting Hive Mind handshake: {}", reason);
                    listener.disconnect(Component.literal(reason));
                    return;
                }
                if (decision.modVersionDiffers()) {
                    HiveMindMod.LOGGER.info(
                        "Accepted Hive Mind client version {} for server {} (protocol {}).",
                        payload.modVersion(),
                        serverVersion,
                        HiveMindHandshakePayload.PROTOCOL_VERSION
                    );
                }
                ((FabricServerConfigurationPacketListenerImpl) listener).completeTask(HiveMindHandshakePayload.TASK_TYPE);
            })
        );

        PayloadTypeRegistry.clientboundPlay().register(HiveMindBondSyncPayload.TYPE, HiveMindBondSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindUnderwaterSyncPayload.TYPE, HiveMindUnderwaterSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindTranslucencySyncPayload.TYPE, HiveMindTranslucencySyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindDamageFeedPayload.TYPE, HiveMindDamageFeedPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindFoodFeedPayload.TYPE, HiveMindFoodFeedPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindAirFeedPayload.TYPE, HiveMindAirFeedPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindGroundSleepPayload.TYPE, HiveMindGroundSleepPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindOnboardingPayload.TYPE, HiveMindOnboardingPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindStateSyncPayload.TYPE, HiveMindStateSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindSharedStoragePayload.TYPE, HiveMindSharedStoragePayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HiveMindOpenSlotGridPayload.TYPE, HiveMindOpenSlotGridPayload.STREAM_CODEC);

        PayloadTypeRegistry.serverboundPlay().register(HiveMindCaveSoundPayload.TYPE, HiveMindCaveSoundPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindCreateHivePayload.TYPE, HiveMindCreateHivePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindJoinHivePayload.TYPE, HiveMindJoinHivePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindHiveActionPayload.TYPE, HiveMindHiveActionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindUpdateHiveMetaPayload.TYPE, HiveMindUpdateHiveMetaPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindUpdateSettingsPayload.TYPE, HiveMindUpdateSettingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindUpdateVisitorToastsPayload.TYPE, HiveMindUpdateVisitorToastsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HiveMindUpdateWorldHiveConfigPayload.TYPE, HiveMindUpdateWorldHiveConfigPayload.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindCaveSoundPayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.onCaveSoundEmitted(
                context.player(),
                payload.soundId(),
                payload.offsetX(),
                payload.offsetY(),
                payload.offsetZ(),
                payload.seed()
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindCreateHivePayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleCreateHive(
                context.player(),
                payload.name(),
                payload.privacyMode(),
                payload.password()
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindJoinHivePayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleJoinHive(
                context.player(),
                payload.hiveId(),
                payload.password()
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindHiveActionPayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleHiveAction(
                context.player(),
                payload
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindUpdateHiveMetaPayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleUpdateHiveMeta(
                context.player(),
                payload.hiveId(),
                payload.privacyMode(),
                payload.changePassword(),
                payload.newPassword()
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindUpdateSettingsPayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleUpdateSettings(
                context.player(),
                payload
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindUpdateVisitorToastsPayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleUpdateVisitorToasts(
                context.player(),
                payload.enabled()
            ))
        );
        ServerPlayNetworking.registerGlobalReceiver(
            HiveMindUpdateWorldHiveConfigPayload.TYPE,
            (payload, context) -> context.server().execute(() -> HiveMindManager.handleUpdateWorldHiveConfig(
                context.player(),
                payload
            ))
        );

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            HiveMindManager.syncStateOnJoin(handler.player);
            HiveMindManager.syncUnderwaterOnJoin(handler.player);
            HiveMindManager.syncTranslucencyOnJoin(handler.player);
        });
    }

    public static void sendHiveState(ServerPlayer player, HiveMindStateSyncPayload payload) {
        if (testStateSyncObserver != null) {
            testStateSyncObserver.accept(player, payload);
        }
        if (player.connection != null && ServerPlayNetworking.canSend(player, HiveMindStateSyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void syncTranslucencyToPlayer(ServerPlayer player, Collection<UUID> translucentIds) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, HiveMindTranslucencySyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, HiveMindTranslucencySyncPayload.of(translucentIds));
        }
    }

    public static void syncTranslucencyToAll(@Nullable MinecraftServer server, Collection<UUID> translucentIds) {
        if (server == null) {
            return;
        }
        HiveMindTranslucencySyncPayload payload = HiveMindTranslucencySyncPayload.of(translucentIds);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection != null && ServerPlayNetworking.canSend(player, HiveMindTranslucencySyncPayload.TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    public static void syncToPlayer(ServerPlayer player) {
        syncToPlayer(player, HiveMindManager.effectiveSettingsForPlayer(player));
    }

    public static void syncToPlayer(ServerPlayer player, HiveSettings settings) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, HiveMindBondSyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, HiveMindBondSyncPayload.fromSettings(settings));
        }
    }

    public static void syncUnderwaterToPlayer(ServerPlayer player, boolean enabled, boolean hiveUnderwater) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, HiveMindUnderwaterSyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, HiveMindUnderwaterSyncPayload.fromState(enabled, hiveUnderwater));
        }
    }

    public static void syncUnderwaterToPlayer(ServerPlayer player, boolean hiveUnderwater) {
        HiveSettings settings = HiveMindManager.effectiveSettingsForPlayer(player);
        syncUnderwaterToPlayer(player, settings.underwaterMuffle(), hiveUnderwater);
    }

    public static void sendGroundSleepUpdate(ServerPlayer sleeper, boolean groundSleeping, Direction orientation) {
        HiveMindGroundSleepPayload payload = new HiveMindGroundSleepPayload(sleeper.getId(), groundSleeping, orientation);
        for (ServerPlayer viewer : sleeper.level().players()) {
            if (viewer.connection != null && ServerPlayNetworking.canSend(viewer, HiveMindGroundSleepPayload.TYPE)) {
                ServerPlayNetworking.send(viewer, payload);
            }
        }
    }

    public static void sendGroundSleepUpdateToViewer(
        ServerPlayer viewer,
        ServerPlayer sleeper,
        boolean groundSleeping,
        Direction orientation
    ) {
        HiveMindGroundSleepPayload payload = new HiveMindGroundSleepPayload(sleeper.getId(), groundSleeping, orientation);
        if (testFeedObserver != null) {
            testFeedObserver.accept(viewer, payload);
        }
        if (viewer.connection != null && ServerPlayNetworking.canSend(viewer, HiveMindGroundSleepPayload.TYPE)) {
            ServerPlayNetworking.send(viewer, payload);
        }
    }

    public static void setTestFeedObserver(@Nullable BiConsumer<ServerPlayer, CustomPacketPayload> observer) {
        testFeedObserver = observer;
    }

    public static void setTestStateSyncObserver(@Nullable BiConsumer<ServerPlayer, HiveMindStateSyncPayload> observer) {
        testStateSyncObserver = observer;
    }

    public static void sendDamageFeed(
        ServerPlayer recipient,
        String victimName,
        DamageIconType iconType,
        float amount
    ) {
        HiveMindDamageFeedPayload payload = new HiveMindDamageFeedPayload(victimName, iconType, amount);
        if (testFeedObserver != null) {
            testFeedObserver.accept(recipient, payload);
        }
        if (recipient.connection != null && ServerPlayNetworking.canSend(recipient, HiveMindDamageFeedPayload.TYPE)) {
            ServerPlayNetworking.send(recipient, payload);
        }
    }

    public static void sendFoodFeed(
        ServerPlayer recipient,
        String eaterName,
        ItemStack foodItem,
        int recoveredFoodPoints
    ) {
        HiveMindFoodFeedPayload payload = new HiveMindFoodFeedPayload(eaterName, foodItem, recoveredFoodPoints);
        if (testFeedObserver != null) {
            testFeedObserver.accept(recipient, payload);
        }
        if (recipient.connection != null && ServerPlayNetworking.canSend(recipient, HiveMindFoodFeedPayload.TYPE)) {
            ServerPlayNetworking.send(recipient, payload);
        }
    }

    public static void sendAirFeed(
        ServerPlayer recipient,
        String playerName,
        int drainedBubbles
    ) {
        HiveMindAirFeedPayload payload = new HiveMindAirFeedPayload(playerName, drainedBubbles);
        if (testFeedObserver != null) {
            testFeedObserver.accept(recipient, payload);
        }
        if (recipient.connection != null && ServerPlayNetworking.canSend(recipient, HiveMindAirFeedPayload.TYPE)) {
            ServerPlayNetworking.send(recipient, payload);
        }
    }

    public static void sendOnboardingToasts(ServerPlayer recipient, HiveMindOnboardingPayload payload) {
        if (testFeedObserver != null) {
            testFeedObserver.accept(recipient, payload);
        }
        if (recipient.connection != null && ServerPlayNetworking.canSend(recipient, HiveMindOnboardingPayload.TYPE)) {
            ServerPlayNetworking.send(recipient, payload);
        }
    }

    public static void sendSharedStorageState(ServerPlayer recipient, HiveMindSharedStoragePayload payload) {
        if (testFeedObserver != null) {
            testFeedObserver.accept(recipient, payload);
        }
        if (recipient.connection != null && ServerPlayNetworking.canSend(recipient, HiveMindSharedStoragePayload.TYPE)) {
            ServerPlayNetworking.send(recipient, payload);
        }
    }

    public static void sendOpenSlotGrid(ServerPlayer recipient, HiveMindOpenSlotGridPayload payload) {
        if (testFeedObserver != null) {
            testFeedObserver.accept(recipient, payload);
        }
        if (recipient.connection != null && ServerPlayNetworking.canSend(recipient, HiveMindOpenSlotGridPayload.TYPE)) {
            ServerPlayNetworking.send(recipient, payload);
        }
    }

    public static void syncToAll(@Nullable MinecraftServer server) {
        if (server == null) {
            return;
        }
        HiveMindBondSyncPayload payload = HiveMindBondSyncPayload.fromConfig();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection != null && ServerPlayNetworking.canSend(player, HiveMindBondSyncPayload.TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    private record HiveMindHandshakeTask(int protocolVersion, String modVersion) implements ConfigurationTask {
        @Override
        public void start(Consumer<Packet<?>> sender) {
            sender.accept(ServerConfigurationNetworking.createClientboundPacket(
                new HiveMindHandshakePayload(this.protocolVersion, this.modVersion)
            ));
        }

        @Override
        public Type type() {
            return HiveMindHandshakePayload.TASK_TYPE;
        }
    }

    private static final class HiveMindUnsupportedClientTask implements ConfigurationTask {
        private static final Type TYPE = new Type("hivemind:unsupported_client");

        @Override
        public void start(Consumer<Packet<?>> sender) {
            // Intentionally stays incomplete until the server thread disconnects the client.
        }

        @Override
        public Type type() {
            return TYPE;
        }
    }
}
