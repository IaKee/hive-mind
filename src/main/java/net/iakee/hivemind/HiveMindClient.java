package net.iakee.hivemind;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientGroundSleepState;
import net.iakee.hivemind.client.ClientHiveActions;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientOnboardingToastController;
import net.iakee.hivemind.client.ClientSharedStorageState;
import net.iakee.hivemind.client.HiveMindHudOverlay;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.network.HiveMindAirFeedPayload;
import net.iakee.hivemind.network.HiveMindBondSyncPayload;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindFoodFeedPayload;
import net.iakee.hivemind.network.HiveMindGroundSleepPayload;
import net.iakee.hivemind.network.HiveMindHandshakePayload;
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.iakee.hivemind.network.HiveMindOpenSlotGridPayload;
import net.iakee.hivemind.network.HiveMindSharedStoragePayload;
import net.iakee.hivemind.network.HiveMindStateSyncPayload;
import net.iakee.hivemind.network.HiveMindTranslucencySyncPayload;
import net.iakee.hivemind.network.HiveMindUnderwaterSyncPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public class HiveMindClient implements ClientModInitializer {
    private static final KeyMapping.Category HIVEMIND_CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "category"));

    private static KeyMapping manageHivesKey;
    private static @Nullable HiveMindHandshakePayload handshakeResponseOverrideForTests = null;

    @Override
    public void onInitializeClient() {
        HiveMindManager.setClientReplicatedEffectFactorSupplier(ClientBondState::getEffectiveEffectsFactor);
        registerHandshakeReceiver();

        manageHivesKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.hivemind.manage_hives",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_H,
            HIVEMIND_CATEGORY
        ));

        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindBondSyncPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientBondState.update(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindUnderwaterSyncPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientBondState.updateUnderwater(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindTranslucencySyncPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientBondState.updateTranslucency(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindStateSyncPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientHiveState.update(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindDamageFeedPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientHudFeedState.pushDamage(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindFoodFeedPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientHudFeedState.pushFood(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindAirFeedPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientHudFeedState.pushAir(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindGroundSleepPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientGroundSleepState.update(context.client(), payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindOnboardingPayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientOnboardingToastController.enqueue(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindSharedStoragePayload.TYPE,
            (payload, context) -> context.client().execute(() -> ClientSharedStorageState.update(payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(
            HiveMindOpenSlotGridPayload.TYPE,
            (payload, context) -> context.client().execute(() ->
                ClientHiveActions.openInventorySlotsScreen(
                    context.client(),
                    null,
                    payload.targetHiveId(),
                    payload.targetHiveDisplayName(),
                    payload.settings()
                )
            )
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ClientOnboardingToastController.tick(client);
            if (client.player != null && manageHivesKey != null) {
                while (manageHivesKey.consumeClick()) {
                    if (client.gui.screen() == null) {
                        ClientHiveActions.openPrimaryHiveScreen(client, null);
                    }
                }
            }
        });

        HiveMindHudOverlay.register();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientBondState.reset();
            ClientHiveState.reset();
            ClientGroundSleepState.reset();
            ClientHudFeedState.reset();
            ClientOnboardingToastController.reset();
            ClientSharedStorageState.reset();
        });
    }

    public static void registerHandshakeReceiver() {
        ClientConfigurationNetworking.registerGlobalReceiver(
            HiveMindHandshakePayload.TYPE,
            (payload, context) -> {
                HiveMindHandshakePayload override = handshakeResponseOverrideForTests;
                HiveMindHandshakePayload response = override != null
                    ? override
                    : new HiveMindHandshakePayload(
                        HiveMindHandshakePayload.PROTOCOL_VERSION,
                        HiveMindHandshakePayload.currentModVersion()
                    );
                context.responseSender().sendPacket(response);
            }
        );
    }

    public static void setHandshakeResponseOverrideForTests(@Nullable HiveMindHandshakePayload override) {
        handshakeResponseOverrideForTests = override;
    }
}
