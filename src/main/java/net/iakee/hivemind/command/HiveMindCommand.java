package net.iakee.hivemind.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.core.service.HiveCleanupService;
import net.iakee.hivemind.core.service.HiveManagementService;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Hive Mind commands for inspecting active groups and managing settings.
 * Restricted to the Singleplayer/LAN host, dedicated server operators, or the server console/RCON.
 * Team membership itself is controlled via vanilla {@code /team}.
 */
public final class HiveMindCommand {
    private HiveMindCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(
                Commands.literal("hivemind")
                    .requires(HiveMindCommand::canUseCommands)
                    .then(Commands.literal("status").executes(HiveMindCommand::executeStatus))
                    .then(Commands.literal("list").executes(HiveMindCommand::executeList))
                    .then(buildSettingsCommand())
                    .then(
                        Commands.literal("cleanup")
                            .requires(HiveMindCommand::canEditSettings)
                            .executes(context -> executeCleanup(
                                context,
                                true,
                                HiveCleanupService.DEFAULT_ORPHAN_RETENTION_DAYS,
                                HiveCleanupService.DEFAULT_INACTIVE_RETENTION_DAYS
                            ))
                            .then(
                                Commands.literal("dry-run")
                                    .executes(context -> executeCleanup(
                                        context,
                                        true,
                                        HiveCleanupService.DEFAULT_ORPHAN_RETENTION_DAYS,
                                        HiveCleanupService.DEFAULT_INACTIVE_RETENTION_DAYS
                                    ))
                                    .then(
                                        Commands.argument("retentionDays", IntegerArgumentType.integer(0, 36500))
                                            .executes(context -> {
                                                int days = IntegerArgumentType.getInteger(context, "retentionDays");
                                                return executeCleanup(context, true, days, days);
                                            })
                                    )
                            )
                            .then(
                                Commands.literal("confirm")
                                    .executes(context -> executeCleanup(
                                        context,
                                        false,
                                        HiveCleanupService.DEFAULT_ORPHAN_RETENTION_DAYS,
                                        HiveCleanupService.DEFAULT_INACTIVE_RETENTION_DAYS
                                    ))
                                    .then(
                                        Commands.argument("retentionDays", IntegerArgumentType.integer(0, 36500))
                                            .executes(context -> {
                                                int days = IntegerArgumentType.getInteger(context, "retentionDays");
                                                return executeCleanup(context, false, days, days);
                                            })
                                    )
                            )
                    )
            )
        );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildSettingsCommand() {
        var hiveArg = Commands.argument("hiveId", StringArgumentType.string())
            .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                HiveMindManager.getCommandHiveSuggestions(context.getSource().getServer()),
                builder
            ))
            .executes(context -> executeSettingsStatus(context, StringArgumentType.getString(context, "hiveId")))
            .then(
                Commands.literal("inherit")
                    .executes(HiveMindCommand::executeInheritGlobalSettings)
            );
        attachPerHiveSettingNodes(hiveArg, true);

        LiteralArgumentBuilder<CommandSourceStack> settingsRoot = Commands.literal("settings")
            .requires(HiveMindCommand::canEditSettings)
            .executes(context -> executeSettingsStatus(context, null))
            .then(boolSetting(HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS, false))
            .then(Commands.literal("reload").executes(HiveMindCommand::executeReloadSettings))
            .then(Commands.literal("hive").then(hiveArg));
        attachPerHiveSettingNodes(settingsRoot, false);
        return settingsRoot;
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> void attachPerHiveSettingNodes(
        ArgumentBuilder<CommandSourceStack, T> parent,
        boolean perHive
    ) {
        parent
            .then(boolSetting(HiveMindConfig.KEY_SHARED_KNOCKBACK, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SHARED_ENDER_PEARL, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SHARED_PORTALS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_UNDERWATER_MUFFLE, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SHARED_CAVE_SOUNDS, perHive))
            .then(mobSoundFilterSetting(perHive))
            .then(
                Commands.literal(HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME)
                    .executes(context -> executeSettingQuery(context, perHive))
                    .then(
                        Commands.argument(
                            "percent",
                            IntegerArgumentType.integer(
                                HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME,
                                HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME
                            )
                        ).executes(context -> executeSetSharedMobSoundVolume(context, perHive))
                    )
            )
            .then(boolSetting(HiveMindConfig.KEY_COMUNISM, perHive))
            .then(boolSetting(HiveMindConfig.KEY_FRIENDLY_PETS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, perHive))
            .then(boolSetting(HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH, perHive))
            .then(boolSetting(HiveMindConfig.KEY_RANDOM_DEATH_LOOT, perHive))
            .then(scalingModeSetting(
                HiveMindConfig.KEY_LAVA_DAMAGE_MODE,
                perHive,
                HiveMindConfig::getLavaDamageMode,
                HiveMindConfig::setLavaDamageMode,
                HiveSettings::lavaDamageMode
            ))
            .then(scalingModeSetting(
                HiveMindConfig.KEY_UNDERWATER_BREATH_MODE,
                perHive,
                HiveMindConfig::getUnderwaterBreathMode,
                HiveMindConfig::setUnderwaterBreathMode,
                HiveSettings::underwaterBreathMode
            ))
            .then(scalingModeSetting(
                HiveMindConfig.KEY_DOT_DAMAGE_MODE,
                perHive,
                HiveMindConfig::getDotDamageMode,
                HiveMindConfig::setDotDamageMode,
                HiveSettings::dotDamageMode
            ))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_EFFECTS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_ADVANCEMENTS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_HOTBAR, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_HELMET, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_CHESTPLATE, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_LEGGINGS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_BOOTS, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SYNC_OFF_HAND, perHive))
            .then(boolSetting(HiveMindConfig.KEY_SHARED_STORAGE, perHive))
            .then(
                Commands.literal("hungerWeight")
                    .executes(context -> executeSettingQuery(context, perHive))
                    .then(
                        Commands.argument(
                            "weight",
                            FloatArgumentType.floatArg(HiveMindConfig.MIN_HUNGER_WEIGHT, HiveMindConfig.MAX_HUNGER_WEIGHT)
                        ).executes(context -> executeSetHungerWeight(context, perHive))
                    )
            )
            .then(
                Commands.literal("xpWeight")
                    .executes(context -> executeSettingQuery(context, perHive))
                    .then(
                        Commands.argument(
                            "weight",
                            FloatArgumentType.floatArg(HiveMindConfig.MIN_XP_WEIGHT, HiveMindConfig.MAX_XP_WEIGHT)
                        ).executes(context -> executeSetXpWeight(context, perHive))
                    )
            )
            .then(
                Commands.literal("affinity")
                    .executes(context -> executeSettingQuery(context, perHive))
                    .then(
                        Commands.argument(
                            "percent",
                            IntegerArgumentType.integer(HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY)
                        ).executes(context -> executeSetAffinity(context, perHive))
                    )
            );
    }

    private static int executeSettingQuery(CommandContext<CommandSourceStack> context, boolean perHive) {
        return executeSettingsStatus(context, perHive ? StringArgumentType.getString(context, "hiveId") : null);
    }

    private static @Nullable String resolveCommandTargetHive(CommandContext<CommandSourceStack> context, boolean perHive) {
        if (!perHive) {
            return HiveMindData.DEFAULT_HIVE_ID;
        }
        String rawHiveId = StringArgumentType.getString(context, "hiveId");
        String resolved = HiveMindManager.resolveCommandTargetHiveId(context.getSource().getServer(), rawHiveId);
        if (resolved == null) {
            reportHiveNotFound(context);
            return null;
        }
        return resolved;
    }

    private static @Nullable ServerPlayer commandInitiator(CommandContext<CommandSourceStack> context) {
        return context.getSource().getEntity() instanceof ServerPlayer player ? player : null;
    }

    private static void sendSettingUpdated(
        CommandContext<CommandSourceStack> context,
        @Nullable String perHiveId,
        String key,
        Component valueComponent,
        boolean percent
    ) {
        Component message;
        if (perHiveId != null) {
            String hiveLabel = HiveManagementService.displayName(perHiveId);
            message = percent
                ? HiveMindLang.translatable("hivemind.command.hive_setting_updated.percent", hiveLabel, key, valueComponent)
                : HiveMindLang.translatable("hivemind.command.hive_setting_updated", hiveLabel, key, valueComponent);
        } else {
            message = percent
                ? HiveMindLang.translatable("hivemind.command.setting_updated.percent", key, valueComponent)
                : HiveMindLang.translatable("hivemind.command.setting_updated", key, valueComponent);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(message, context.getSource()),
            true
        );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> boolSetting(String key, boolean perHive) {
        return Commands.literal(key)
            .executes(context -> executeSettingQuery(context, perHive))
            .then(
                Commands.argument("enabled", BoolArgumentType.bool())
                    .executes(context -> {
                        String targetHiveId = resolveCommandTargetHive(context, perHive);
                        if (targetHiveId == null) {
                            return 0;
                        }
                        boolean enabled = BoolArgumentType.getBool(context, "enabled");
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
                            boolean persisted = HiveMindManager.applyBooleanSetting(server, initiator, key, enabled);
                            if (!persisted) {
                                return reportSaveFailure(context);
                            }
                        } else {
                            HiveSettings updated = HiveMindManager.updateHiveSettingsFromCommand(
                                server,
                                initiator,
                                targetHiveId,
                                settings -> settings.withBooleanSetting(key, enabled)
                            );
                            if (updated == null) {
                                return reportHiveNotFound(context);
                            }
                        }
                        sendSettingUpdated(
                            context,
                            perHive ? targetHiveId : null,
                            key,
                            HiveMindLang.translatable(enabled ? "hivemind.command.on" : "hivemind.command.off"),
                            false
                        );
                        return 1;
                    })
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> scalingModeSetting(
        String key,
        boolean perHive,
        Supplier<HiveMindConfig.MultiMemberScalingMode> globalGetter,
        Function<HiveMindConfig.MultiMemberScalingMode, Boolean> globalSetter,
        Function<HiveSettings, HiveMindConfig.MultiMemberScalingMode> hiveGetter
    ) {
        LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal(key)
            .executes(context -> executeSettingQuery(context, perHive));
        for (HiveMindConfig.MultiMemberScalingMode mode : HiveMindConfig.MultiMemberScalingMode.values()) {
            builder.then(
                Commands.literal(mode.configValue())
                    .executes(context -> {
                        String targetHiveId = resolveCommandTargetHive(context, perHive);
                        if (targetHiveId == null) {
                            return 0;
                        }
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        HiveMindConfig.MultiMemberScalingMode updated;
                        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
                            boolean persisted = globalSetter.apply(mode);
                            updated = globalGetter.get();
                            HiveMindManager.onConfigChanged(server, initiator);
                            if (!persisted) {
                                return reportSaveFailure(context);
                            }
                        } else {
                            HiveSettings result = HiveMindManager.updateHiveSettingsFromCommand(
                                server,
                                initiator,
                                targetHiveId,
                                settings -> settings.withScalingModeSetting(key, mode)
                            );
                            if (result == null) {
                                return reportHiveNotFound(context);
                            }
                            updated = hiveGetter.apply(result);
                        }
                        sendSettingUpdated(
                            context,
                            perHive ? targetHiveId : null,
                            key,
                            HiveMindLang.translatable(updated.translationKey()),
                            false
                        );
                        return 1;
                    })
            );
        }
        return builder;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> mobSoundFilterSetting(boolean perHive) {
        LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal(HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER)
            .executes(context -> executeSettingQuery(context, perHive));
        for (HiveMindConfig.MobSoundFilter filter : HiveMindConfig.MobSoundFilter.values()) {
            builder.then(
                Commands.literal(filter.configValue())
                    .executes(context -> {
                        String targetHiveId = resolveCommandTargetHive(context, perHive);
                        if (targetHiveId == null) {
                            return 0;
                        }
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        HiveMindConfig.MobSoundFilter updated;
                        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
                            boolean persisted = HiveMindConfig.setSharedMobSoundFilter(filter);
                            updated = HiveMindConfig.getSharedMobSoundFilter();
                            HiveMindManager.onConfigChanged(server, initiator);
                            if (!persisted) {
                                return reportSaveFailure(context);
                            }
                        } else {
                            HiveSettings result = HiveMindManager.updateHiveSettingsFromCommand(
                                server,
                                initiator,
                                targetHiveId,
                                settings -> settings.withSharedMobSoundFilter(filter)
                            );
                            if (result == null) {
                                return reportHiveNotFound(context);
                            }
                            updated = result.sharedMobSoundFilter();
                        }
                        sendSettingUpdated(
                            context,
                            perHive ? targetHiveId : null,
                            HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER,
                            HiveMindLang.translatable(updated.translationKey()),
                            false
                        );
                        return 1;
                    })
            );
        }
        return builder;
    }

    private static int executeSetSharedMobSoundVolume(CommandContext<CommandSourceStack> context, boolean perHive) {
        String targetHiveId = resolveCommandTargetHive(context, perHive);
        if (targetHiveId == null) {
            return 0;
        }
        int percent = IntegerArgumentType.getInteger(context, "percent");
        MinecraftServer server = context.getSource().getServer();
        ServerPlayer initiator = commandInitiator(context);
        int updated;
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            boolean persisted = HiveMindConfig.setSharedMobSoundVolumePercent(percent);
            updated = HiveMindConfig.getSharedMobSoundVolumePercent();
            HiveMindManager.onConfigChanged(server, initiator);
            if (!persisted) {
                return reportSaveFailure(context);
            }
        } else {
            HiveSettings result = HiveMindManager.updateHiveSettingsFromCommand(
                server,
                initiator,
                targetHiveId,
                settings -> settings.withSharedMobSoundVolume(percent)
            );
            if (result == null) {
                return reportHiveNotFound(context);
            }
            updated = result.sharedMobSoundVolume();
        }
        sendSettingUpdated(
            context,
            perHive ? targetHiveId : null,
            HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME,
            Component.literal(Integer.toString(updated)),
            true
        );
        return 1;
    }

    /**
     * Restricts Hive Mind commands strictly to the Singleplayer/LAN host, dedicated server operators,
     * or the dedicated server console/RCON.
     */
    public static boolean canUseCommands(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        if (server == null) {
            return false;
        }
        if (source.getEntity() == null) {
            return Commands.LEVEL_OWNERS.check(source.permissions());
        }
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return false;
        }
        if (server.isSingleplayer()) {
            return server.isSingleplayerOwner(player.nameAndId());
        }
        return server.getPlayerList().isOp(player.nameAndId())
            || Commands.LEVEL_GAMEMASTERS.check(source.permissions());
    }

    /**
     * Checks whether a player is eligible to use Hive Mind commands and see the Hive Commands onboarding toast.
     */
    public static boolean canUseCommands(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return false;
        }
        if (server.isSingleplayer()) {
            return server.isSingleplayerOwner(player.nameAndId());
        }
        return server.getPlayerList().isOp(player.nameAndId())
            || Commands.LEVEL_GAMEMASTERS.check(player.permissions());
    }

    /**
     * Restricts mod settings strictly to the Singleplayer/LAN host, dedicated server operators,
     * or the dedicated server console/RCON.
     */
    public static boolean canEditSettings(CommandSourceStack source) {
        return canUseCommands(source);
    }

    private static MutableComponent formatSettingsSummary(
        HiveSettings settings,
        boolean includeVisitorToasts,
        boolean visitorTutorialToastsEnabled
    ) {
        MutableComponent summary = Component.empty()
            .append(HiveMindLang.translatable(
                "hivemind.settings.affinity",
                settings.affinity(),
                HiveMindLang.translatable(
                    settings.isFullAffinity()
                        ? "hivemind.settings.affinity.linked_tag"
                        : "hivemind.settings.affinity.unlinked_tag"
                )
            ))
            .append(" | ")
            .append(HiveMindLang.translatable(
                "hivemind.settings.hunger_weight",
                String.format(Locale.ROOT, "%.2f", settings.hungerWeight())
            ))
            .append(" | ")
            .append(HiveMindLang.translatable(
                "hivemind.settings.xp_weight",
                String.format(Locale.ROOT, "%.2f", settings.xpWeight())
            ));

        if (includeVisitorToasts) {
            appendSettingStatus(summary, "hivemind.settings.visitor_toasts", visitorTutorialToastsEnabled);
        }
        appendSettingStatus(summary, "hivemind.settings.sync_effects", settings.syncEffects());
        appendSettingStatus(summary, "hivemind.settings.sync_advancements", settings.syncAdvancements());
        appendSettingStatus(summary, "hivemind.settings.sync_hotbar", settings.syncHotbar());
        appendSettingStatus(summary, "hivemind.settings.sync_helmet", settings.syncHelmet());
        appendSettingStatus(summary, "hivemind.settings.sync_chestplate", settings.syncChestplate());
        appendSettingStatus(summary, "hivemind.settings.sync_leggings", settings.syncLeggings());
        appendSettingStatus(summary, "hivemind.settings.sync_boots", settings.syncBoots());
        appendSettingStatus(summary, "hivemind.settings.sync_main_hand", settings.syncMainHand());
        appendSettingStatus(summary, "hivemind.settings.sync_off_hand", settings.syncOffHand());
        appendSettingStatus(summary, "hivemind.settings.shared_storage", settings.sharedStorage());
        appendSettingStatus(summary, "hivemind.settings.shared_knockback", settings.sharedKnockback());
        appendSettingStatus(summary, "hivemind.settings.shared_ender_pearl", settings.sharedEnderPearl());
        appendSettingStatus(summary, "hivemind.settings.shared_portals", settings.sharedPortals());
        appendSettingStatus(summary, "hivemind.settings.underwater_muffle", settings.underwaterMuffle());
        appendSettingStatus(summary, "hivemind.settings.shared_mob_sounds", settings.sharedMobSounds());
        appendSettingStatus(summary, "hivemind.settings.shared_cave_sounds", settings.sharedCaveSounds());
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.shared_mob_sound_filter"))
            .append(": ")
            .append(HiveMindLang.translatable(settings.sharedMobSoundFilter().translationKey()));
        summary.append(" | ")
            .append(HiveMindLang.translatable(
                "hivemind.settings.shared_mob_sound_volume",
                settings.sharedMobSoundVolume()
            ));
        appendSettingStatus(summary, "hivemind.settings.friendly_pets", settings.friendlyPets());
        appendSettingStatus(summary, "hivemind.settings.exclude_creative", settings.excludeCreativeFromDeath());
        appendSettingStatus(summary, "hivemind.settings.wipe_creative", settings.wipeCreativeInventoryOnDeath());
        appendSettingStatus(summary, "hivemind.settings.random_death_loot", settings.randomDeathLoot());
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.lava_damage_mode"))
            .append(": ")
            .append(HiveMindLang.translatable(settings.lavaDamageMode().translationKey()));
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.underwater_breath_mode"))
            .append(": ")
            .append(HiveMindLang.translatable(settings.underwaterBreathMode().translationKey()));
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.dot_damage_mode"))
            .append(": ")
            .append(HiveMindLang.translatable(settings.dotDamageMode().translationKey()));
        appendSettingStatus(summary, "hivemind.settings.comunism", settings.comunism());
        return summary;
    }

    private static void appendSettingStatus(MutableComponent summary, String labelKey, boolean enabled) {
        summary.append(" | ")
            .append(HiveMindLang.translatable(labelKey))
            .append(": ")
            .append(HiveMindLang.translatable(enabled ? "hivemind.command.on" : "hivemind.command.off"));
    }

    private static int executeSettingsStatus(CommandContext<CommandSourceStack> context, @Nullable String rawHiveId) {
        if (rawHiveId == null) {
            Component summary = formatSettingsSummary(
                HiveMindConfig.toHiveSettings(),
                true,
                HiveMindConfig.isVisitorTutorialToastsEnabled()
            );
            context.getSource().sendSuccess(
                () -> HiveMindLang.localizeForSource(
                    HiveMindLang.translatable("hivemind.command.settings_status", summary),
                    context.getSource()
                ),
                false
            );
            return 1;
        }
        MinecraftServer server = context.getSource().getServer();
        String targetHiveId = HiveMindManager.resolveCommandTargetHiveId(server, rawHiveId);
        if (targetHiveId == null) {
            return reportHiveNotFound(context);
        }
        HiveSettings settings = HiveMindManager.getEffectiveSettingsForHive(server, targetHiveId);
        boolean isWorld = HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId);
        boolean isCustom = HiveMindManager.isHiveCustomSettings(server, targetHiveId);
        Component summary = formatSettingsSummary(
            settings,
            isWorld,
            HiveMindConfig.isVisitorTutorialToastsEnabled()
        );
        Component sourceLabel = HiveMindLang.translatable(
            isCustom
                ? "hivemind.command.hive_settings_source.custom"
                : "hivemind.command.hive_settings_source.global"
        );
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable(
                    "hivemind.command.hive_settings_status",
                    HiveManagementService.displayName(targetHiveId),
                    sourceLabel,
                    summary
                ),
                context.getSource()
            ),
            false
        );
        return 1;
    }

    private static int executeInheritGlobalSettings(CommandContext<CommandSourceStack> context) {
        String targetHiveId = resolveCommandTargetHive(context, true);
        if (targetHiveId == null) {
            return 0;
        }
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            context.getSource().sendFailure(
                HiveMindLang.localizeForSource(
                    HiveMindLang.translatable("hivemind.command.hive_settings_inherit_world_error"),
                    context.getSource()
                )
            );
            return 0;
        }
        if (!HiveMindManager.clearHiveCustomSettingsFromCommand(
            context.getSource().getServer(),
            commandInitiator(context),
            targetHiveId
        )) {
            return reportHiveNotFound(context);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable(
                    "hivemind.command.hive_settings_inherited",
                    HiveManagementService.displayName(targetHiveId)
                ),
                context.getSource()
            ),
            true
        );
        return 1;
    }

    private static int executeSetHungerWeight(CommandContext<CommandSourceStack> context, boolean perHive) {
        return executeSetFloatSetting(
            context,
            perHive,
            HiveMindConfig.KEY_HUNGER_WEIGHT,
            "weight",
            HiveMindConfig::setHungerWeight,
            HiveMindConfig::getHungerWeight,
            HiveSettings::hungerWeight
        );
    }

    private static int executeSetXpWeight(CommandContext<CommandSourceStack> context, boolean perHive) {
        return executeSetFloatSetting(
            context,
            perHive,
            HiveMindConfig.KEY_XP_WEIGHT,
            "weight",
            HiveMindConfig::setXpWeight,
            HiveMindConfig::getXpWeight,
            HiveSettings::xpWeight
        );
    }

    private static int executeSetFloatSetting(
        CommandContext<CommandSourceStack> context,
        boolean perHive,
        String key,
        String argName,
        Function<Float, Boolean> globalSetter,
        Supplier<Float> globalGetter,
        Function<HiveSettings, Float> hiveGetter
    ) {
        String targetHiveId = resolveCommandTargetHive(context, perHive);
        if (targetHiveId == null) {
            return 0;
        }
        float value = FloatArgumentType.getFloat(context, argName);
        MinecraftServer server = context.getSource().getServer();
        ServerPlayer initiator = commandInitiator(context);
        float updated;
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            boolean persisted = globalSetter.apply(value);
            updated = globalGetter.get();
            HiveMindManager.onConfigChanged(server, initiator);
            if (!persisted) {
                return reportSaveFailure(context);
            }
        } else {
            HiveSettings result = HiveMindManager.updateHiveSettingsFromCommand(
                server,
                initiator,
                targetHiveId,
                settings -> settings.withFloatSetting(key, value)
            );
            if (result == null) {
                return reportHiveNotFound(context);
            }
            updated = hiveGetter.apply(result);
        }
        sendSettingUpdated(
            context,
            perHive ? targetHiveId : null,
            key,
            Component.literal(String.format(Locale.ROOT, "%.2f", updated)),
            false
        );
        return 1;
    }

    private static int executeSetAffinity(CommandContext<CommandSourceStack> context, boolean perHive) {
        String targetHiveId = resolveCommandTargetHive(context, perHive);
        if (targetHiveId == null) {
            return 0;
        }
        int percent = IntegerArgumentType.getInteger(context, "percent");
        MinecraftServer server = context.getSource().getServer();
        ServerPlayer initiator = commandInitiator(context);
        int updated;
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            boolean persisted = HiveMindConfig.setAffinityPercent(percent);
            updated = HiveMindConfig.getAffinityPercent();
            HiveMindManager.onConfigChanged(server, initiator);
            if (!persisted) {
                return reportSaveFailure(context);
            }
        } else {
            HiveSettings result = HiveMindManager.updateHiveSettingsFromCommand(
                server,
                initiator,
                targetHiveId,
                settings -> settings.withAffinity(percent)
            );
            if (result == null) {
                return reportHiveNotFound(context);
            }
            updated = result.affinity();
        }
        sendSettingUpdated(
            context,
            perHive ? targetHiveId : null,
            HiveMindConfig.KEY_AFFINITY,
            Component.literal(Integer.toString(updated)),
            true
        );
        return 1;
    }

    private static int executeReloadSettings(CommandContext<CommandSourceStack> context) {
        MinecraftServer server = context.getSource().getServer();
        ServerPlayer initiator = commandInitiator(context);
        HiveMindConfig.ReloadResult result = HiveMindManager.reloadConfig(server, initiator);
        Component summary = formatSettingsSummary(
            HiveMindConfig.toHiveSettings(),
            true,
            HiveMindConfig.isVisitorTutorialToastsEnabled()
        );
        if (result.status() == HiveMindConfig.ReloadStatus.FAILED_APPLIED_NOT_PERSISTED) {
            String reason = result.errorMessage() != null ? result.errorMessage() : "I/O error";
            context.getSource().sendFailure(
                HiveMindLang.localizeForSource(
                    HiveMindLang.translatable("hivemind.command.settings_reload_applied_not_persisted", reason, summary),
                    context.getSource()
                )
            );
            return 0;
        }
        if (!result.isSuccess()) {
            String reason = result.errorMessage() != null ? result.errorMessage() : "I/O error";
            context.getSource().sendFailure(
                HiveMindLang.localizeForSource(
                    HiveMindLang.translatable("hivemind.command.settings_reload_failed", reason, summary),
                    context.getSource()
                )
            );
            return 0;
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.settings_reloaded", summary),
                context.getSource()
            ),
            true
        );
        return 1;
    }

    private static int reportHiveNotFound(CommandContext<CommandSourceStack> context) {
        context.getSource().sendFailure(
            HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.gui.error.hive_not_found"),
                context.getSource()
            )
        );
        return 0;
    }

    private static int reportSaveFailure(CommandContext<CommandSourceStack> context) {
        String reason = HiveMindConfig.getLastSaveErrorMessage();
        if (reason == null || reason.isBlank()) {
            reason = "I/O error";
        }
        context.getSource().sendFailure(
            HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.settings_save_failed", reason),
                context.getSource()
            )
        );
        return 0;
    }

    private static int executeStatus(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MinecraftServer server = context.getSource().getServer();
        String hiveId = HiveMindManager.getHiveId(player);
        HiveSettings settings = HiveMindManager.effectiveSettingsForPlayer(player);
        List<ServerPlayer> onlineMembers = HiveMindManager.getOnlineMembers(server, hiveId);
        int hungerScale = HiveMindManager.getHungerScaleDenominator(server, hiveId);
        String memberNames = onlineMembers.stream()
            .map(p -> p.getGameProfile().name())
            .collect(Collectors.joining(", "));
        Component membersText = memberNames.isEmpty()
            ? HiveMindLang.translatable("hivemind.command.status.none")
            : Component.literal(memberNames);
        Component sharedKbText = HiveMindLang.translatable(
            settings.sharedKnockback() ? "hivemind.command.on" : "hivemind.command.off"
        );

        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable(
                    "hivemind.command.status",
                    hiveId,
                    onlineMembers.size(),
                    membersText,
                    settings.affinity(),
                    String.format(Locale.ROOT, "%.2f", settings.hungerWeight()),
                    hungerScale,
                    String.format(Locale.ROOT, "%.2f", settings.xpWeight()),
                    hungerScale,
                    sharedKbText,
                    String.format(Locale.ROOT, "%.1f", player.getHealth()),
                    player.getFoodData().getFoodLevel(),
                    player.experienceLevel
                ),
                context.getSource()
            ),
            false
        );
        return 1;
    }

    private static int executeList(CommandContext<CommandSourceStack> context) {
        MinecraftServer server = context.getSource().getServer();
        HiveMindData data = HiveMindData.get(server);
        if (data.getAll().isEmpty()) {
            context.getSource().sendSuccess(
                () -> HiveMindLang.localizeForSource(
                    HiveMindLang.translatable("hivemind.command.list.empty"),
                    context.getSource()
                ),
                false
            );
            return 1;
        }

        MutableComponent entries = Component.empty();
        boolean first = true;
        for (var hive : data.getAll()) {
            if (!first) {
                entries.append(" | ");
            }
            first = false;
            List<ServerPlayer> members = HiveMindManager.getOnlineMembers(server, hive.getId());
            String names = members.stream()
                .map(p -> p.getGameProfile().name())
                .collect(Collectors.joining(", "));
            entries.append(
                names.isEmpty()
                    ? HiveMindLang.translatable("hivemind.command.list.entry", hive.getId(), members.size())
                    : HiveMindLang.translatable("hivemind.command.list.entry.named", hive.getId(), members.size(), names)
            );
        }

        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.list", entries),
                context.getSource()
            ),
            false
        );
        return 1;
    }

    private static int executeCleanup(
        CommandContext<CommandSourceStack> context,
        boolean dryRun,
        int orphanRetentionDays,
        int inactiveRetentionDays
    ) {
        MinecraftServer server = context.getSource().getServer();
        HiveCleanupService.CleanupReport report = dryRun
            ? HiveMindManager.inspectCleanup(server, orphanRetentionDays, inactiveRetentionDays)
            : HiveMindManager.executeCleanup(server, orphanRetentionDays, inactiveRetentionDays);

        String orphanedSummary = report.orphanedTeamHives().isEmpty()
            ? "-"
            : String.join(", ", report.orphanedTeamHives());
        String inactiveSummary = report.inactiveEmptyTeamHives().isEmpty()
            ? "-"
            : String.join(", ", report.inactiveEmptyTeamHives());
        String stalePersonalSummary = report.stalePersonalStates().isEmpty()
            ? "-"
            : report.stalePersonalStates().stream()
                .map(Object::toString)
                .collect(Collectors.joining(", "));

        String key = dryRun ? "hivemind.command.cleanup.dry_run" : "hivemind.command.cleanup.executed";
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable(
                    key,
                    report.orphanedTeamHives().size(),
                    orphanedSummary,
                    report.inactiveEmptyTeamHives().size(),
                    inactiveSummary,
                    report.stalePersonalStates().size() + " (" + stalePersonalSummary + ")",
                    report.totalCount()
                ),
                context.getSource()
            ),
            !dryRun
        );
        return report.totalCount();
    }
}
