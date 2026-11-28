package net.iakee.hivemind.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.core.service.TeamLifecycleService;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;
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
                    .then(
                        Commands.literal("settings")
                            .requires(HiveMindCommand::canEditSettings)
                            .executes(HiveMindCommand::executeSettingsStatus)
                            .then(boolSetting(HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS))
                            .then(boolSetting(HiveMindConfig.KEY_SHARED_KNOCKBACK))
                            .then(boolSetting(HiveMindConfig.KEY_SHARED_ENDER_PEARL))
                            .then(boolSetting(HiveMindConfig.KEY_SHARED_PORTALS))
                            .then(boolSetting(HiveMindConfig.KEY_UNDERWATER_MUFFLE))
                            .then(boolSetting(HiveMindConfig.KEY_SHARED_MOB_SOUNDS))
                            .then(boolSetting(HiveMindConfig.KEY_SHARED_CAVE_SOUNDS))
                            .then(mobSoundFilterSetting())
                            .then(
                                Commands.literal(HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME)
                                    .executes(HiveMindCommand::executeSettingsStatus)
                                    .then(
                                        Commands.argument(
                                            "percent",
                                            IntegerArgumentType.integer(
                                                HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME,
                                                HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME
                                            )
                                        ).executes(HiveMindCommand::executeSetSharedMobSoundVolume)
                                    )
                            )
                            .then(boolSetting(HiveMindConfig.KEY_COMUNISM))
                            .then(boolSetting(HiveMindConfig.KEY_FRIENDLY_PETS))
                            .then(boolSetting(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH))
                            .then(boolSetting(HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH))
                            .then(boolSetting(HiveMindConfig.KEY_RANDOM_DEATH_LOOT))
                            .then(scalingModeSetting(
                                HiveMindConfig.KEY_LAVA_DAMAGE_MODE,
                                HiveMindConfig::getLavaDamageMode,
                                HiveMindConfig::setLavaDamageMode
                            ))
                            .then(scalingModeSetting(
                                HiveMindConfig.KEY_UNDERWATER_BREATH_MODE,
                                HiveMindConfig::getUnderwaterBreathMode,
                                HiveMindConfig::setUnderwaterBreathMode
                            ))
                            .then(scalingModeSetting(
                                HiveMindConfig.KEY_DOT_DAMAGE_MODE,
                                HiveMindConfig::getDotDamageMode,
                                HiveMindConfig::setDotDamageMode
                            ))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_EFFECTS))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_ADVANCEMENTS))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_HOTBAR))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_HELMET))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_CHESTPLATE))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_LEGGINGS))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_BOOTS))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_MAIN_HAND))
                            .then(boolSetting(HiveMindConfig.KEY_SYNC_OFF_HAND))
                            .then(
                                Commands.literal("hungerWeight")
                                    .executes(HiveMindCommand::executeSettingsStatus)
                                    .then(
                                        Commands.argument(
                                            "weight",
                                            FloatArgumentType.floatArg(HiveMindConfig.MIN_HUNGER_WEIGHT, HiveMindConfig.MAX_HUNGER_WEIGHT)
                                        ).executes(HiveMindCommand::executeSetHungerWeight)
                                    )
                            )
                            .then(
                                Commands.literal("xpWeight")
                                    .executes(HiveMindCommand::executeSettingsStatus)
                                    .then(
                                        Commands.argument(
                                            "weight",
                                            FloatArgumentType.floatArg(HiveMindConfig.MIN_XP_WEIGHT, HiveMindConfig.MAX_XP_WEIGHT)
                                        ).executes(HiveMindCommand::executeSetXpWeight)
                                    )
                            )
                            .then(
                                Commands.literal("affinity")
                                    .executes(HiveMindCommand::executeSettingsStatus)
                                    .then(
                                        Commands.argument(
                                            "percent",
                                            IntegerArgumentType.integer(HiveMindConfig.MIN_AFFINITY, HiveMindConfig.MAX_AFFINITY)
                                        ).executes(HiveMindCommand::executeSetAffinity)
                                    )
                            )
                            .then(
                                Commands.literal("reload")
                                    .executes(HiveMindCommand::executeReloadSettings)
                            )
                    )
                    .then(
                        Commands.literal("cleanup")
                            .requires(HiveMindCommand::canEditSettings)
                            .executes(context -> executeCleanup(
                                context,
                                true,
                                TeamLifecycleService.DEFAULT_ORPHAN_RETENTION_DAYS,
                                TeamLifecycleService.DEFAULT_INACTIVE_RETENTION_DAYS
                            ))
                            .then(
                                Commands.literal("dry-run")
                                    .executes(context -> executeCleanup(
                                        context,
                                        true,
                                        TeamLifecycleService.DEFAULT_ORPHAN_RETENTION_DAYS,
                                        TeamLifecycleService.DEFAULT_INACTIVE_RETENTION_DAYS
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
                                        TeamLifecycleService.DEFAULT_ORPHAN_RETENTION_DAYS,
                                        TeamLifecycleService.DEFAULT_INACTIVE_RETENTION_DAYS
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

    private static LiteralArgumentBuilder<CommandSourceStack> boolSetting(String key) {
        return Commands.literal(key)
            .executes(HiveMindCommand::executeSettingsStatus)
            .then(
                Commands.argument("enabled", BoolArgumentType.bool())
                    .executes(context -> {
                        boolean enabled = BoolArgumentType.getBool(context, "enabled");
                        ServerPlayer initiator = context.getSource().getEntity() instanceof ServerPlayer player ? player : null;
                        boolean persisted = HiveMindManager.applyBooleanSetting(
                            context.getSource().getServer(), initiator, key, enabled
                        );
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        context.getSource().sendSuccess(
                            () -> HiveMindLang.localizeForSource(
                                HiveMindLang.translatable(
                                    "hivemind.command.setting_updated",
                                    key,
                                    HiveMindLang.translatable(enabled ? "hivemind.command.on" : "hivemind.command.off")
                                ),
                                context.getSource()
                            ),
                            true
                        );
                        return 1;
                    })
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> scalingModeSetting(
        String key,
        java.util.function.Supplier<HiveMindConfig.MultiMemberScalingMode> getter,
        Function<HiveMindConfig.MultiMemberScalingMode, Boolean> setter
    ) {
        LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal(key)
            .executes(HiveMindCommand::executeSettingsStatus);
        for (HiveMindConfig.MultiMemberScalingMode mode : HiveMindConfig.MultiMemberScalingMode.values()) {
            builder.then(
                Commands.literal(mode.configValue())
                    .executes(context -> {
                        boolean persisted = setter.apply(mode);
                        HiveMindConfig.MultiMemberScalingMode updated = getter.get();
                        HiveMindManager.onConfigChanged(context.getSource().getServer());
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        context.getSource().sendSuccess(
                            () -> HiveMindLang.localizeForSource(
                                HiveMindLang.translatable(
                                    "hivemind.command.setting_updated",
                                    key,
                                    HiveMindLang.translatable(updated.translationKey())
                                ),
                                context.getSource()
                            ),
                            true
                        );
                        return 1;
                    })
            );
        }
        return builder;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> mobSoundFilterSetting() {
        LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal(HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER)
            .executes(HiveMindCommand::executeSettingsStatus);
        for (HiveMindConfig.MobSoundFilter filter : HiveMindConfig.MobSoundFilter.values()) {
            builder.then(
                Commands.literal(filter.configValue())
                    .executes(context -> {
                        boolean persisted = HiveMindConfig.setSharedMobSoundFilter(filter);
                        HiveMindConfig.MobSoundFilter updated = HiveMindConfig.getSharedMobSoundFilter();
                        HiveMindManager.onConfigChanged(context.getSource().getServer());
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        context.getSource().sendSuccess(
                            () -> HiveMindLang.localizeForSource(
                                HiveMindLang.translatable(
                                    "hivemind.command.setting_updated",
                                    HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER,
                                    HiveMindLang.translatable(updated.translationKey())
                                ),
                                context.getSource()
                            ),
                            true
                        );
                        return 1;
                    })
            );
        }
        return builder;
    }

    private static int executeSetSharedMobSoundVolume(CommandContext<CommandSourceStack> context) {
        int percent = IntegerArgumentType.getInteger(context, "percent");
        boolean persisted = HiveMindConfig.setSharedMobSoundVolumePercent(percent);
        int updated = HiveMindConfig.getSharedMobSoundVolumePercent();
        HiveMindManager.onConfigChanged(context.getSource().getServer());
        if (!persisted) {
            return reportSaveFailure(context);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.setting_updated.percent", HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME, updated),
                context.getSource()
            ),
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

    private static MutableComponent formatSettingsSummary() {
        MutableComponent summary = Component.empty()
            .append(HiveMindLang.translatable(
                "hivemind.settings.affinity",
                HiveMindConfig.getAffinityPercent(),
                HiveMindLang.translatable(
                    HiveMindConfig.getAffinityPercent() == HiveMindConfig.MAX_AFFINITY
                        ? "hivemind.settings.affinity.linked_tag"
                        : "hivemind.settings.affinity.unlinked_tag"
                )
            ))
            .append(" | ")
            .append(HiveMindLang.translatable(
                "hivemind.settings.hunger_weight",
                String.format(Locale.ROOT, "%.2f", HiveMindConfig.getHungerWeight())
            ))
            .append(" | ")
            .append(HiveMindLang.translatable(
                "hivemind.settings.xp_weight",
                String.format(Locale.ROOT, "%.2f", HiveMindConfig.getXpWeight())
            ));

        appendSettingStatus(summary, "hivemind.settings.visitor_toasts", HiveMindConfig.isVisitorTutorialToastsEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_effects", HiveMindConfig.isSyncEffectsEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_advancements", HiveMindConfig.isSyncAdvancementsEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_hotbar", HiveMindConfig.isSyncHotbarEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_helmet", HiveMindConfig.isSyncHelmetEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_chestplate", HiveMindConfig.isSyncChestplateEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_leggings", HiveMindConfig.isSyncLeggingsEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_boots", HiveMindConfig.isSyncBootsEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_main_hand", HiveMindConfig.isSyncMainHandEnabled());
        appendSettingStatus(summary, "hivemind.settings.sync_off_hand", HiveMindConfig.isSyncOffHandEnabled());
        appendSettingStatus(summary, "hivemind.settings.shared_knockback", HiveMindConfig.isSharedKnockbackEnabled());
        appendSettingStatus(summary, "hivemind.settings.shared_ender_pearl", HiveMindConfig.isSharedEnderPearlEnabled());
        appendSettingStatus(summary, "hivemind.settings.shared_portals", HiveMindConfig.isSharedPortalsEnabled());
        appendSettingStatus(summary, "hivemind.settings.underwater_muffle", HiveMindConfig.isUnderwaterMuffleEnabled());
        appendSettingStatus(summary, "hivemind.settings.shared_mob_sounds", HiveMindConfig.isSharedMobSoundsEnabled());
        appendSettingStatus(summary, "hivemind.settings.shared_cave_sounds", HiveMindConfig.isSharedCaveSoundsEnabled());
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.shared_mob_sound_filter"))
            .append(": ")
            .append(HiveMindLang.translatable(HiveMindConfig.getSharedMobSoundFilter().translationKey()));
        summary.append(" | ")
            .append(HiveMindLang.translatable(
                "hivemind.settings.shared_mob_sound_volume",
                HiveMindConfig.getSharedMobSoundVolumePercent()
            ));
        appendSettingStatus(summary, "hivemind.settings.friendly_pets", HiveMindConfig.isFriendlyPetsEnabled());
        appendSettingStatus(summary, "hivemind.settings.exclude_creative", HiveMindConfig.isExcludeCreativeFromDeathEnabled());
        appendSettingStatus(summary, "hivemind.settings.wipe_creative", HiveMindConfig.isWipeCreativeInventoryOnDeathEnabled());
        appendSettingStatus(summary, "hivemind.settings.random_death_loot", HiveMindConfig.isRandomDeathLootEnabled());
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.lava_damage_mode"))
            .append(": ")
            .append(HiveMindLang.translatable(HiveMindConfig.getLavaDamageMode().translationKey()));
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.underwater_breath_mode"))
            .append(": ")
            .append(HiveMindLang.translatable(HiveMindConfig.getUnderwaterBreathMode().translationKey()));
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.dot_damage_mode"))
            .append(": ")
            .append(HiveMindLang.translatable(HiveMindConfig.getDotDamageMode().translationKey()));
        appendSettingStatus(summary, "hivemind.settings.comunism", HiveMindConfig.isComunismEnabled());
        return summary;
    }

    private static void appendSettingStatus(MutableComponent summary, String labelKey, boolean enabled) {
        summary.append(" | ")
            .append(HiveMindLang.translatable(labelKey))
            .append(": ")
            .append(HiveMindLang.translatable(enabled ? "hivemind.command.on" : "hivemind.command.off"));
    }

    private static int executeSettingsStatus(CommandContext<CommandSourceStack> context) {
        Component summary = formatSettingsSummary();
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.settings_status", summary),
                context.getSource()
            ),
            false
        );
        return 1;
    }

    private static int executeSetHungerWeight(CommandContext<CommandSourceStack> context) {
        float weight = FloatArgumentType.getFloat(context, "weight");
        boolean persisted = HiveMindConfig.setHungerWeight(weight);
        float updated = HiveMindConfig.getHungerWeight();
        HiveMindManager.onConfigChanged(context.getSource().getServer());
        if (!persisted) {
            return reportSaveFailure(context);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.setting_updated", "hungerWeight", String.format(Locale.ROOT, "%.2f", updated)),
                context.getSource()
            ),
            true
        );
        return 1;
    }

    private static int executeSetXpWeight(CommandContext<CommandSourceStack> context) {
        float weight = FloatArgumentType.getFloat(context, "weight");
        boolean persisted = HiveMindConfig.setXpWeight(weight);
        float updated = HiveMindConfig.getXpWeight();
        HiveMindManager.onConfigChanged(context.getSource().getServer());
        if (!persisted) {
            return reportSaveFailure(context);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.setting_updated", "xpWeight", String.format(Locale.ROOT, "%.2f", updated)),
                context.getSource()
            ),
            true
        );
        return 1;
    }

    private static int executeSetAffinity(CommandContext<CommandSourceStack> context) {
        int percent = IntegerArgumentType.getInteger(context, "percent");
        boolean persisted = HiveMindConfig.setAffinityPercent(percent);
        int updated = HiveMindConfig.getAffinityPercent();
        HiveMindManager.onConfigChanged(context.getSource().getServer());
        if (!persisted) {
            return reportSaveFailure(context);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable("hivemind.command.setting_updated.percent", "affinity", updated),
                context.getSource()
            ),
            true
        );
        return 1;
    }

    private static int executeReloadSettings(CommandContext<CommandSourceStack> context) {
        MinecraftServer server = context.getSource().getServer();
        ServerPlayer initiator = context.getSource().getEntity() instanceof ServerPlayer player ? player : null;
        HiveMindConfig.ReloadResult result = HiveMindManager.reloadConfig(server, initiator);
        Component summary = formatSettingsSummary();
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
        net.iakee.hivemind.config.HiveSettings settings = HiveMindManager.effectiveSettingsForPlayer(player);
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
        TeamLifecycleService.CleanupReport report = dryRun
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
