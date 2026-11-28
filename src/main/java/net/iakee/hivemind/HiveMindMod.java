package net.iakee.hivemind;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.iakee.hivemind.command.HiveMindCommand;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.effect.HiveMindMobEffects;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.network.HiveMindNetworking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HiveMindMod implements ModInitializer {
    public static final String MOD_ID = "hivemind";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("Initializing Hive Mind");

        HiveMindConfig.load();
        HiveMindMobEffects.register();
        HiveMindNetworking.register();
        HiveMindCommand.register();

        ServerLifecycleEvents.SERVER_STARTED.register(HiveMindManager::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPED.register(HiveMindManager::onServerStopped);
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> HiveMindManager.onBeforeSave(server));

        ServerTickEvents.END_SERVER_TICK.register(HiveMindManager::onEndServerTick);

        ServerPlayerEvents.JOIN.register(HiveMindManager::onPlayerJoin);
        ServerPlayerEvents.LEAVE.register(HiveMindManager::onPlayerLeave);
        ServerPlayerEvents.AFTER_RESPAWN.register(HiveMindManager::onPlayerAfterRespawn);
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) ->
            HiveMindManager.onPlayerChangedWorld(player)
        );

        ServerLivingEntityEvents.AFTER_DAMAGE.register(HiveMindManager::onAfterDamage);
        ServerLivingEntityEvents.AFTER_DEATH.register(HiveMindManager::onPlayerDeath);
    }
}
