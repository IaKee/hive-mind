package net.iakee.hivemind.core.service;

import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Full per-server coordination context implemented by {@code HiveMindCoordinator}.
 * Aggregates all narrow {@link HiveMindContexts} sub-interfaces.
 */
public interface HiveMindContext extends
    HiveMindContexts.TeamLifecycle,
    HiveMindContexts.HiveCleanup,
    HiveMindContexts.InventoryAmmo,
    HiveMindContexts.EffectSync,
    HiveMindContexts.SharedVitals,
    HiveMindContexts.DamageAndKnockback,
    HiveMindContexts.EnvironmentSync,
    HiveMindContexts.Progression,
    HiveMindContexts.GroundSleep,
    HiveMindContexts.SocialEntity,
    HiveMindContexts.DeathCascade,
    HiveMindContexts.Teleport,
    HiveMindContexts.AudioSync,
    HiveMindContexts.SharedStorage {

    double FRACTIONAL_EPSILON = HiveMindContexts.FRACTIONAL_EPSILON;

    Map<UUID, String> playerHives();

    Map<UUID, String> knownPlayerHives();

    Set<ServerPlayer> attachedPlayers();

    SharedVitalsService sharedVitals();

    DamageAndKnockbackService damageAndKnockback();

    ProgressionService progression();

    GroundSleepService groundSleep();

    SocialEntityService socialEntity();

    DeathCascadeService deathCascade();

    TeleportService teleport();

    AudioSyncService audioSync();

    HiveCleanupService hiveCleanup();

    SharedStorageService sharedStorage();
}
