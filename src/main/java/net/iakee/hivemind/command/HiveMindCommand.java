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
import net.iakee.hivemind.config.DefaultHiveJoinMode;
import net.iakee.hivemind.config.HiveInvitePermission;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HiveSettings;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindLang;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.core.service.HiveCleanupService;
import net.iakee.hivemind.core.service.HiveManagementService;
import net.iakee.hivemind.core.service.HiveWorldBackupService;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindOpenSlotGridPayload;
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
                    .executes(HiveMindCommand::executeHelp)
                    .then(Commands.literal("help").executes(HiveMindCommand::executeHelp))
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
            .then(boolSetting(HiveMindConfig.KEY_SHOW_KOFI_BUTTON, false))
            .then(allowNoHiveSetting())
            .then(defaultHiveNameSetting())
            .then(defaultHiveJoinModeSetting())
            .then(defaultHiveMembersSetting())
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
            .then(slotsSetting(perHive))
            .then(boolSetting(HiveMindConfig.KEY_SHARED_STORAGE, perHive))
            .then(invitePermissionSetting(perHive))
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

    private static LiteralArgumentBuilder<CommandSourceStack> slotsSetting(boolean perHive) {
        return Commands.literal("slots")
            .executes(context -> executeSlotsStatus(context, perHive))
            .then(Commands.literal("ui").executes(context -> executeOpenSlotsUi(context, perHive)))
            .then(
                Commands.literal("set")
                    .then(
                        Commands.argument("spec", StringArgumentType.greedyString())
                            .executes(context -> executeSetSlotsSpec(context, perHive))
                    )
            )
            .then(
                Commands.literal("slot")
                    .then(
                        Commands.argument("index", IntegerArgumentType.integer(0, HiveMindConfig.INVENTORY_SLOT_COUNT - 1))
                            .then(
                                Commands.argument("enabled", BoolArgumentType.bool())
                                    .executes(context -> executeSetSingleSlot(context, perHive))
                            )
                    )
            )
            .then(
                Commands.literal("range")
                    .then(
                        Commands.argument("from", IntegerArgumentType.integer(0, HiveMindConfig.INVENTORY_SLOT_COUNT - 1))
                            .then(
                                Commands.argument("to", IntegerArgumentType.integer(0, HiveMindConfig.INVENTORY_SLOT_COUNT - 1))
                                    .then(
                                        Commands.argument("enabled", BoolArgumentType.bool())
                                            .executes(context -> executeSetSlotRange(context, perHive))
                                    )
                            )
                    )
            )
            .then(
                Commands.literal("row")
                    .then(slotRowSubcommand("hotbar", 0, 8, perHive))
                    .then(slotRowSubcommand("row1", 9, 17, perHive))
                    .then(slotRowSubcommand("row2", 18, 26, perHive))
                    .then(slotRowSubcommand("row3", 27, 35, perHive))
                    .then(slotRowSubcommand("main", 9, 35, perHive))
            )
            .then(
                Commands.literal("preset")
                    .then(slotPresetSubcommand("all", HiveMindConfig.ALL_INVENTORY_SLOTS_MASK, perHive))
                    .then(slotPresetSubcommand("hotbar-only", HiveMindConfig.HOTBAR_SLOT_MASK, perHive))
                    .then(slotPresetSubcommand("main-only", HiveMindConfig.MAIN_INVENTORY_SLOT_MASK, perHive))
                    .then(slotPresetSubcommand("none", 0L, perHive))
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> slotRowSubcommand(
        String literal,
        int from,
        int to,
        boolean perHive
    ) {
        return Commands.literal(literal)
            .then(
                Commands.argument("enabled", BoolArgumentType.bool())
                    .executes(context -> applySlotMaskMutation(
                        context,
                        perHive,
                        mask -> applyRangeToMask(mask, from, to, BoolArgumentType.getBool(context, "enabled"))
                    ))
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> slotPresetSubcommand(
        String literal,
        long targetMask,
        boolean perHive
    ) {
        return Commands.literal(literal)
            .executes(context -> applySlotMaskMutation(context, perHive, ignored -> targetMask));
    }

    private static int executeSlotsStatus(CommandContext<CommandSourceStack> context, boolean perHive) {
        String targetHiveId = resolveCommandTargetHive(context, perHive);
        if (targetHiveId == null) {
            return 0;
        }
        MinecraftServer server = context.getSource().getServer();
        HiveSettings settings = HiveMindManager.getEffectiveSettingsForHive(server, targetHiveId);
        String hiveLabel = HiveManagementService.displayName(targetHiveId, HiveMindData.get(server), server);
        String maskText = HiveSettings.formatSlotMask(settings.syncedInventorySlotsMask());
        int count = settings.syncedInventorySlotCount();
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable(
                    "hivemind.command.slots_status",
                    hiveLabel,
                    maskText,
                    count,
                    HiveMindLang.translatable(settings.syncMainHand() ? "hivemind.command.on" : "hivemind.command.off"),
                    HiveMindLang.translatable(settings.syncOffHand() ? "hivemind.command.on" : "hivemind.command.off"),
                    HiveMindLang.translatable(settings.syncHelmet() ? "hivemind.command.on" : "hivemind.command.off"),
                    HiveMindLang.translatable(settings.syncChestplate() ? "hivemind.command.on" : "hivemind.command.off"),
                    HiveMindLang.translatable(settings.syncLeggings() ? "hivemind.command.on" : "hivemind.command.off"),
                    HiveMindLang.translatable(settings.syncBoots() ? "hivemind.command.on" : "hivemind.command.off")
                ),
                context.getSource()
            ),
            false
        );
        return 1;
    }

    private static int executeOpenSlotsUi(CommandContext<CommandSourceStack> context, boolean perHive) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String targetHiveId = resolveCommandTargetHive(context, perHive);
        if (targetHiveId == null) {
            return 0;
        }
        MinecraftServer server = context.getSource().getServer();
        HiveSettings settings = HiveMindManager.getEffectiveSettingsForHive(server, targetHiveId);
        String displayName = HiveManagementService.displayName(targetHiveId, HiveMindData.get(server), server);
        HiveMindNetworking.sendOpenSlotGrid(
            player,
            new HiveMindOpenSlotGridPayload(targetHiveId, displayName, settings)
        );
        return 1;
    }

    private static int executeSetSlotsSpec(CommandContext<CommandSourceStack> context, boolean perHive) {
        String rawSpec = StringArgumentType.getString(context, "spec");
        final long parsedMask;
        try {
            parsedMask = HiveSettings.parseSlotMask(rawSpec);
        } catch (IllegalArgumentException e) {
            context.getSource().sendFailure(
                HiveMindLang.localizeForSource(
                    HiveMindLang.translatable("hivemind.command.slots_invalid_spec", rawSpec),
                    context.getSource()
                )
            );
            return 0;
        }
        return applySlotMaskMutation(context, perHive, ignored -> parsedMask);
    }

    private static int executeSetSingleSlot(CommandContext<CommandSourceStack> context, boolean perHive) {
        int index = IntegerArgumentType.getInteger(context, "index");
        boolean enabled = BoolArgumentType.getBool(context, "enabled");
        return applySlotMaskMutation(context, perHive, mask -> {
            long bit = 1L << index;
            return enabled ? (mask | bit) : (mask & ~bit);
        });
    }

    private static int executeSetSlotRange(CommandContext<CommandSourceStack> context, boolean perHive) {
        int from = IntegerArgumentType.getInteger(context, "from");
        int to = IntegerArgumentType.getInteger(context, "to");
        boolean enabled = BoolArgumentType.getBool(context, "enabled");
        int start = Math.min(from, to);
        int end = Math.max(from, to);
        return applySlotMaskMutation(context, perHive, mask -> applyRangeToMask(mask, start, end, enabled));
    }

    private static long applyRangeToMask(long currentMask, int from, int to, boolean enabled) {
        long rangeMask = 0L;
        for (int s = from; s <= to; s++) {
            rangeMask |= (1L << s);
        }
        return enabled ? (currentMask | rangeMask) : (currentMask & ~rangeMask);
    }

    private static int applySlotMaskMutation(
        CommandContext<CommandSourceStack> context,
        boolean perHive,
        java.util.function.LongUnaryOperator maskOperator
    ) {
        String targetHiveId = resolveCommandTargetHive(context, perHive);
        if (targetHiveId == null) {
            return 0;
        }
        MinecraftServer server = context.getSource().getServer();
        ServerPlayer initiator = commandInitiator(context);
        HiveSettings updated;
        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
            HiveSettings current = HiveMindConfig.toHiveSettings();
            long nextMask = maskOperator.applyAsLong(current.syncedInventorySlotsMask()) & HiveMindConfig.ALL_INVENTORY_SLOTS_MASK;
            HiveMindConfig.SlotSyncState nextSlots = current.slotSyncState().withSyncedInventorySlotsMask(nextMask);
            boolean persisted = HiveMindManager.applySlotSyncState(server, initiator, nextSlots);
            if (!persisted) {
                return reportSaveFailure(context);
            }
            updated = HiveMindConfig.toHiveSettings();
        } else {
            updated = HiveMindManager.updateHiveSettingsFromCommand(
                server,
                initiator,
                targetHiveId,
                settings -> {
                    long nextMask = maskOperator.applyAsLong(settings.syncedInventorySlotsMask()) & HiveMindConfig.ALL_INVENTORY_SLOTS_MASK;
                    return settings.withSyncedInventorySlotsMask(nextMask);
                }
            );
            if (updated == null) {
                return reportHiveNotFound(context);
            }
        }
        String maskText = HiveSettings.formatSlotMask(updated.syncedInventorySlotsMask())
            + " (" + updated.syncedInventorySlotCount() + "/36)";
        sendSettingUpdated(
            context,
            perHive ? targetHiveId : null,
            HiveMindConfig.KEY_SYNCED_INVENTORY_SLOTS,
            Component.literal(maskText),
            false
        );
        return 1;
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
            MinecraftServer server = context.getSource().getServer();
            String hiveLabel = HiveManagementService.displayName(perHiveId, HiveMindData.get(server), server);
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

    private static LiteralArgumentBuilder<CommandSourceStack> invitePermissionSetting(boolean perHive) {
        LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal(HiveMindConfig.KEY_INVITE_PERMISSION)
            .executes(context -> executeSettingQuery(context, perHive));
        for (HiveInvitePermission permission : HiveInvitePermission.values()) {
            builder.then(
                Commands.literal(permission.configValue())
                    .executes(context -> {
                        String targetHiveId = resolveCommandTargetHive(context, perHive);
                        if (targetHiveId == null) {
                            return 0;
                        }
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        HiveInvitePermission updated;
                        if (HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId)) {
                            boolean persisted = HiveMindConfig.setInvitePermission(permission);
                            updated = HiveMindConfig.getInvitePermission();
                            HiveMindManager.onConfigChanged(server, initiator);
                            if (!persisted) {
                                return reportSaveFailure(context);
                            }
                        } else {
                            HiveSettings result = HiveMindManager.updateHiveSettingsFromCommand(
                                server,
                                initiator,
                                targetHiveId,
                                settings -> settings.withInvitePermission(permission)
                            );
                            if (result == null) {
                                return reportHiveNotFound(context);
                            }
                            updated = result.invitePermission();
                        }
                        sendSettingUpdated(
                            context,
                            perHive ? targetHiveId : null,
                            HiveMindConfig.KEY_INVITE_PERMISSION,
                            HiveMindLang.translatable(updated.translationKey()),
                            false
                        );
                        return 1;
                    })
            );
        }
        return builder;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> allowNoHiveSetting() {
        return Commands.literal(HiveMindConfig.KEY_ALLOW_NO_HIVE)
            .executes(context -> executeSettingQuery(context, false))
            .then(
                Commands.argument("enabled", BoolArgumentType.bool())
                    .executes(context -> {
                        boolean enabled = BoolArgumentType.getBool(context, "enabled");
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        boolean persisted = HiveMindConfig.applyWorldHiveConfig(
                            HiveMindConfig.getDefaultHiveName(),
                            HiveMindConfig.getDefaultHiveJoinMode(),
                            HiveMindConfig.getDefaultHiveMembers(),
                            enabled
                        );
                        HiveMindManager.onConfigChanged(server, initiator);
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        sendSettingUpdated(
                            context,
                            null,
                            HiveMindConfig.KEY_ALLOW_NO_HIVE,
                            HiveMindLang.translatable(enabled ? "hivemind.command.on" : "hivemind.command.off"),
                            false
                        );
                        return 1;
                    })
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> defaultHiveNameSetting() {
        return Commands.literal(HiveMindConfig.KEY_DEFAULT_HIVE_NAME)
            .executes(context -> executeSettingQuery(context, false))
            .then(
                Commands.literal("clear")
                    .executes(context -> {
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        boolean persisted = HiveMindConfig.applyWorldHiveConfig(
                            "",
                            HiveMindConfig.getDefaultHiveJoinMode(),
                            HiveMindConfig.getDefaultHiveMembers(),
                            HiveMindConfig.isAllowNoHive()
                        );
                        HiveMindManager.onConfigChanged(server, initiator);
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        sendSettingUpdated(
                            context,
                            null,
                            HiveMindConfig.KEY_DEFAULT_HIVE_NAME,
                            Component.literal(HiveMindConfig.resolveDefaultHiveBaseName(server)),
                            false
                        );
                        return 1;
                    })
            )
            .then(
                Commands.argument("name", StringArgumentType.greedyString())
                    .executes(context -> {
                        String rawName = StringArgumentType.getString(context, "name");
                        MinecraftServer server = context.getSource().getServer();
                        String cleanName = HiveMindConfig.sanitizeDefaultHiveName(rawName);
                        if (!HiveMindManager.isDefaultHiveNameAvailable(server, cleanName)) {
                            context.getSource().sendFailure(
                                HiveMindLang.localizeForSource(
                                    HiveMindLang.translatable("hivemind.gui.error.name_taken", cleanName),
                                    context.getSource()
                                )
                            );
                            return 0;
                        }
                        ServerPlayer initiator = commandInitiator(context);
                        boolean persisted = HiveMindConfig.applyWorldHiveConfig(
                            cleanName,
                            HiveMindConfig.getDefaultHiveJoinMode(),
                            HiveMindConfig.getDefaultHiveMembers(),
                            HiveMindConfig.isAllowNoHive()
                        );
                        HiveMindManager.onConfigChanged(server, initiator);
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        sendSettingUpdated(
                            context,
                            null,
                            HiveMindConfig.KEY_DEFAULT_HIVE_NAME,
                            Component.literal(HiveMindConfig.resolveDefaultHiveBaseName(server)),
                            false
                        );
                        return 1;
                    })
            );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> defaultHiveJoinModeSetting() {
        LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal(HiveMindConfig.KEY_DEFAULT_HIVE_JOIN_MODE)
            .executes(context -> executeSettingQuery(context, false));
        for (DefaultHiveJoinMode mode : DefaultHiveJoinMode.values()) {
            builder.then(
                Commands.literal(mode.configValue())
                    .executes(context -> {
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        boolean persisted = HiveMindConfig.applyWorldHiveConfig(
                            HiveMindConfig.getDefaultHiveName(),
                            mode,
                            HiveMindConfig.getDefaultHiveMembers(),
                            HiveMindConfig.isAllowNoHive()
                        );
                        HiveMindManager.onConfigChanged(server, initiator);
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        sendSettingUpdated(
                            context,
                            null,
                            HiveMindConfig.KEY_DEFAULT_HIVE_JOIN_MODE,
                            HiveMindLang.translatable(mode.translationKey()),
                            false
                        );
                        return 1;
                    })
            );
        }
        return builder;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> defaultHiveMembersSetting() {
        return Commands.literal(HiveMindConfig.KEY_DEFAULT_HIVE_MEMBERS)
            .executes(context -> executeSettingQuery(context, false))
            .then(
                Commands.literal("clear")
                    .executes(context -> {
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        boolean persisted = HiveMindConfig.applyWorldHiveConfig(
                            HiveMindConfig.getDefaultHiveName(),
                            HiveMindConfig.getDefaultHiveJoinMode(),
                            "",
                            HiveMindConfig.isAllowNoHive()
                        );
                        HiveMindManager.onConfigChanged(server, initiator);
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        sendSettingUpdated(
                            context,
                            null,
                            HiveMindConfig.KEY_DEFAULT_HIVE_MEMBERS,
                            Component.literal("(none)"),
                            false
                        );
                        return 1;
                    })
            )
            .then(
                Commands.argument("members", StringArgumentType.greedyString())
                    .executes(context -> {
                        String rawMembers = StringArgumentType.getString(context, "members");
                        MinecraftServer server = context.getSource().getServer();
                        ServerPlayer initiator = commandInitiator(context);
                        boolean persisted = HiveMindConfig.applyWorldHiveConfig(
                            HiveMindConfig.getDefaultHiveName(),
                            HiveMindConfig.getDefaultHiveJoinMode(),
                            rawMembers,
                            HiveMindConfig.isAllowNoHive()
                        );
                        HiveMindManager.onConfigChanged(server, initiator);
                        if (!persisted) {
                            return reportSaveFailure(context);
                        }
                        String updated = HiveMindConfig.getDefaultHiveMembers();
                        sendSettingUpdated(
                            context,
                            null,
                            HiveMindConfig.KEY_DEFAULT_HIVE_MEMBERS,
                            Component.literal(updated.isEmpty() ? "(none)" : updated),
                            false
                        );
                        return 1;
                    })
            );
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
        @Nullable MinecraftServer server,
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
            summary.append(" | ")
                .append(HiveMindLang.translatable("hivemind.settings.default_hive_name"))
                .append(": ")
                .append(HiveMindConfig.resolveDefaultHiveBaseName(server));
            summary.append(" | ")
                .append(HiveMindLang.translatable("hivemind.settings.default_hive_join_mode"))
                .append(": ")
                .append(HiveMindLang.translatable(HiveMindConfig.getDefaultHiveJoinMode().translationKey()));
            appendSettingStatus(summary, "hivemind.settings.allow_no_hive", HiveMindConfig.isAllowNoHive());
            appendSettingStatus(summary, "hivemind.settings.show_kofi_button", HiveMindConfig.isShowKofiButtonEnabled());
        }
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.invite_permission"))
            .append(": ")
            .append(HiveMindLang.translatable(settings.invitePermission().translationKey()));
        appendSettingStatus(summary, "hivemind.settings.sync_effects", settings.syncEffects());
        appendSettingStatus(summary, "hivemind.settings.sync_advancements", settings.syncAdvancements());
        appendSettingStatus(summary, "hivemind.settings.sync_hotbar", settings.syncHotbar());
        appendSettingStatus(summary, "hivemind.settings.sync_helmet", settings.syncHelmet());
        appendSettingStatus(summary, "hivemind.settings.sync_chestplate", settings.syncChestplate());
        appendSettingStatus(summary, "hivemind.settings.sync_leggings", settings.syncLeggings());
        appendSettingStatus(summary, "hivemind.settings.sync_boots", settings.syncBoots());
        appendSettingStatus(summary, "hivemind.settings.sync_main_hand", settings.syncMainHand());
        appendSettingStatus(summary, "hivemind.settings.sync_off_hand", settings.syncOffHand());
        summary.append(" | ")
            .append(HiveMindLang.translatable("hivemind.settings.synced_slots"))
            .append(": ")
            .append(HiveSettings.formatSlotMask(settings.syncedInventorySlotsMask()))
            .append(" (")
            .append(Integer.toString(settings.syncedInventorySlotCount()))
            .append("/36)");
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
        MinecraftServer server = context.getSource().getServer();
        if (rawHiveId == null) {
            Component summary = formatSettingsSummary(
                server,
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
        String targetHiveId = HiveMindManager.resolveCommandTargetHiveId(server, rawHiveId);
        if (targetHiveId == null) {
            return reportHiveNotFound(context);
        }
        HiveSettings settings = HiveMindManager.getEffectiveSettingsForHive(server, targetHiveId);
        boolean isWorld = HiveMindData.DEFAULT_HIVE_ID.equals(targetHiveId);
        boolean isCustom = HiveMindManager.isHiveCustomSettings(server, targetHiveId);
        Component summary = formatSettingsSummary(
            server,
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
                    HiveManagementService.displayName(targetHiveId, HiveMindData.get(server), server),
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
        MinecraftServer server = context.getSource().getServer();
        if (!HiveMindManager.clearHiveCustomSettingsFromCommand(
            server,
            commandInitiator(context),
            targetHiveId
        )) {
            return reportHiveNotFound(context);
        }
        context.getSource().sendSuccess(
            () -> HiveMindLang.localizeForSource(
                HiveMindLang.translatable(
                    "hivemind.command.hive_settings_inherited",
                    HiveManagementService.displayName(targetHiveId, HiveMindData.get(server), server)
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
            server,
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

    public static int executeHelp(CommandContext<CommandSourceStack> context) {
        String[] keys = {
            "hivemind.command.help.title",
            "hivemind.command.help.status",
            "hivemind.command.help.list",
            "hivemind.command.help.settings",
            "hivemind.command.help.hive_settings",
            "hivemind.command.help.slots",
            "hivemind.command.help.reload",
            "hivemind.command.help.cleanup"
        };
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            MutableComponent line = HiveMindLang.translatable(key);
            if (i == 0) {
                line.withStyle(net.minecraft.ChatFormatting.GOLD);
            } else {
                line.withStyle(net.minecraft.ChatFormatting.GRAY);
            }
            context.getSource().sendSuccess(
                () -> HiveMindLang.localizeForSource(line, context.getSource()),
                false
            );
        }
        return 1;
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
        if (!dryRun) {
            HiveWorldBackupService.BackupResult backup = HiveWorldBackupService.backupBeforeCleanup(server);
            if (!backup.success()) {
                String reason = backup.errorMessage() != null ? backup.errorMessage() : "unknown I/O error";
                context.getSource().sendFailure(Component.literal("Hive Mind cleanup aborted: world backup failed (" + reason + ")"));
                return 0;
            }
            context.getSource().sendSuccess(
                () -> Component.literal("Hive Mind world backup created: " + backup.path()),
                false
            );
        }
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
