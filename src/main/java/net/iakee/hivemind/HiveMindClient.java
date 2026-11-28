package net.iakee.hivemind;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientGroundSleepState;
import net.iakee.hivemind.client.ClientHudFeedState;
import net.iakee.hivemind.client.ClientOnboardingToastController;
import net.iakee.hivemind.client.HiveMindHudOverlay;
import net.iakee.hivemind.network.HiveMindAirFeedPayload;
import net.iakee.hivemind.network.HiveMindBondSyncPayload;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindFoodFeedPayload;
import net.iakee.hivemind.network.HiveMindGroundSleepPayload;
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.iakee.hivemind.network.HiveMindTranslucencySyncPayload;
import net.iakee.hivemind.network.HiveMindUnderwaterSyncPayload;

public class HiveMindClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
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
        ClientTickEvents.END_CLIENT_TICK.register(ClientOnboardingToastController::tick);
        HiveMindHudOverlay.register();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientBondState.reset();
            ClientGroundSleepState.reset();
            ClientHudFeedState.reset();
            ClientOnboardingToastController.reset();
        });
    }
}
