package net.iakee.hivemind.config;

import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveMindConfig.MobSoundFilter;
import net.iakee.hivemind.config.HiveMindConfig.MultiMemberScalingMode;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

/**
 * Stateless {@link Properties} parsing, validation, and atomic file persistence for Hive Mind config.
 */
public final class HiveMindConfigStorage {
    private static final String FILE_COMMENTS =
        "Hive Mind settings\n"
            + "Disabling sync for any inventory/equipment slot (syncHotbar, syncOffHand, syncHelmet, syncChestplate, syncLeggings, syncBoots) drops currently shared items in-world before switching those slots to per-player storage. syncMainHand requires syncHotbar and syncs only the selected main-hand item across members.\n"
            + "affinity must be between 0 and 100 (values outside 0..100 are unsupported and reset to 100).";

    private HiveMindConfigStorage() {
    }

    public record ParsedConfig(
        HiveSettings settings,
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton,
        boolean humorousDeathMessages,
        boolean invalidAffinityResetPending,
        boolean resaveNeeded
    ) {
        public ParsedConfig(
            HiveSettings settings,
            boolean visitorTutorialToasts,
            boolean invalidAffinityResetPending,
            boolean resaveNeeded
        ) {
            this(
                settings,
                visitorTutorialToasts,
                HiveMindConfig.DEFAULT_WORLD_HIVE_NAME,
                DefaultHiveJoinMode.EVERYONE,
                "",
                true,
                true,
                false,
                invalidAffinityResetPending,
                resaveNeeded
            );
        }
    }

    public record SaveResult(boolean success, @Nullable String errorMessage) {
    }

    public static Path getBackupPath(Path configPath) {
        return configPath.resolveSibling(configPath.getFileName().toString() + ".bak");
    }

    public static Properties loadProperties(Path path) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        }
        return props;
    }

    public static ParsedConfig parse(Properties props) {
        boolean sharedKnockback = parseBoolean(props, HiveMindConfig.KEY_SHARED_KNOCKBACK, true);
        boolean sharedEnderPearl = parseBoolean(props, HiveMindConfig.KEY_SHARED_ENDER_PEARL, true);
        boolean sharedPortals = parseBoolean(props, HiveMindConfig.KEY_SHARED_PORTALS, true);
        boolean underwaterMuffle = parseBoolean(props, HiveMindConfig.KEY_UNDERWATER_MUFFLE, true);
        boolean sharedMobSounds = parseBoolean(props, HiveMindConfig.KEY_SHARED_MOB_SOUNDS, true);
        MobSoundFilter sharedMobSoundFilter = MobSoundFilter.parseConfigValue(
            props.getProperty(HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER)
        );
        int sharedMobSoundVolume = parsePercent(
            props.getProperty(HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME),
            HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME,
            HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME,
            HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME
        );
        boolean sharedCaveSounds = parseBoolean(props, HiveMindConfig.KEY_SHARED_CAVE_SOUNDS, true);
        MultiMemberScalingMode lavaDamageMode = MultiMemberScalingMode.parseConfigValue(
            HiveMindConfig.KEY_LAVA_DAMAGE_MODE,
            props.getProperty(HiveMindConfig.KEY_LAVA_DAMAGE_MODE)
        );
        MultiMemberScalingMode underwaterBreathMode = MultiMemberScalingMode.parseConfigValue(
            HiveMindConfig.KEY_UNDERWATER_BREATH_MODE,
            props.getProperty(HiveMindConfig.KEY_UNDERWATER_BREATH_MODE)
        );
        MultiMemberScalingMode dotDamageMode = MultiMemberScalingMode.parseConfigValue(
            HiveMindConfig.KEY_DOT_DAMAGE_MODE,
            props.getProperty(HiveMindConfig.KEY_DOT_DAMAGE_MODE)
        );
        boolean comunism = parseBoolean(props, HiveMindConfig.KEY_COMUNISM, false);
        boolean friendlyPets = parseBoolean(props, HiveMindConfig.KEY_FRIENDLY_PETS, true);
        boolean excludeCreative = parseBoolean(props, HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, true);
        boolean wipeCreative = parseBoolean(props, HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH, true);
        boolean randomDeathLoot = parseBoolean(props, HiveMindConfig.KEY_RANDOM_DEATH_LOOT, true);
        float hungerWeight = parseWeight(
            props.getProperty(HiveMindConfig.KEY_HUNGER_WEIGHT, "1.0"),
            HiveMindConfig.MIN_HUNGER_WEIGHT,
            HiveMindConfig.MAX_HUNGER_WEIGHT
        );
        float xpWeight = parseWeight(
            props.getProperty(HiveMindConfig.KEY_XP_WEIGHT, "1.0"),
            HiveMindConfig.MIN_XP_WEIGHT,
            HiveMindConfig.MAX_XP_WEIGHT
        );

        String rawAffinity = props.getProperty(HiveMindConfig.KEY_AFFINITY);
        int affinity;
        boolean invalidAffinityResetPending;
        boolean resaveNeeded = false;
        if (rawAffinity != null && !isValidAffinityRaw(rawAffinity)) {
            affinity = HiveMindConfig.MAX_AFFINITY;
            invalidAffinityResetPending = true;
            resaveNeeded = true;
        } else {
            affinity = parsePercent(
                rawAffinity != null ? rawAffinity : "100",
                HiveMindConfig.MAX_AFFINITY,
                HiveMindConfig.MIN_AFFINITY,
                HiveMindConfig.MAX_AFFINITY
            );
            invalidAffinityResetPending = false;
        }

        boolean syncEffects = parseBoolean(props, HiveMindConfig.KEY_SYNC_EFFECTS, true);
        boolean syncAdvancements = parseBoolean(props, HiveMindConfig.KEY_SYNC_ADVANCEMENTS, true);
        boolean syncHotbar = parseBoolean(props, HiveMindConfig.KEY_SYNC_HOTBAR, true);
        String rawSyncedSlots = props.getProperty(HiveMindConfig.KEY_SYNCED_INVENTORY_SLOTS);
        long syncedInventorySlotsMask = rawSyncedSlots != null
            ? HiveSettings.parseSlotMask(rawSyncedSlots)
            : (syncHotbar ? HiveMindConfig.ALL_INVENTORY_SLOTS_MASK : HiveMindConfig.MAIN_INVENTORY_SLOT_MASK);
        boolean syncHelmet = parseBoolean(props, HiveMindConfig.KEY_SYNC_HELMET, true);
        boolean syncChestplate = parseBoolean(props, HiveMindConfig.KEY_SYNC_CHESTPLATE, true);
        boolean syncLeggings = parseBoolean(props, HiveMindConfig.KEY_SYNC_LEGGINGS, true);
        boolean syncBoots = parseBoolean(props, HiveMindConfig.KEY_SYNC_BOOTS, true);
        boolean syncMainHand = parseBoolean(props, HiveMindConfig.KEY_SYNC_MAIN_HAND, false);
        boolean syncOffHand = parseBoolean(props, HiveMindConfig.KEY_SYNC_OFF_HAND, false);
        boolean sharedStorage = parseBoolean(props, HiveMindConfig.KEY_SHARED_STORAGE, false);
        HiveInvitePermission invitePermission = HiveInvitePermission.parseConfigValue(
            props.getProperty(HiveMindConfig.KEY_INVITE_PERMISSION)
        );
        boolean visitorTutorialToasts = parseBoolean(props, HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS, true);
        String defaultHiveName = HiveMindConfig.sanitizeDefaultHiveName(
            props.getProperty(HiveMindConfig.KEY_DEFAULT_HIVE_NAME)
        );
        DefaultHiveJoinMode defaultHiveJoinMode = DefaultHiveJoinMode.parseConfigValue(
            props.getProperty(HiveMindConfig.KEY_DEFAULT_HIVE_JOIN_MODE)
        );
        String defaultHiveMembers = HiveMindConfig.sanitizeDefaultHiveMembers(
            props.getProperty(HiveMindConfig.KEY_DEFAULT_HIVE_MEMBERS)
        );
        boolean allowNoHive = parseBoolean(props, HiveMindConfig.KEY_ALLOW_NO_HIVE, true);
        boolean showKofiButton = parseBoolean(props, HiveMindConfig.KEY_SHOW_KOFI_BUTTON, true);
        boolean humorousDeathMessages = parseBoolean(props, HiveMindConfig.KEY_HUMOROUS_DEATH_MESSAGES, false);

        HiveSettings settings = new HiveSettings(
            sharedKnockback,
            sharedEnderPearl,
            sharedPortals,
            underwaterMuffle,
            sharedMobSounds,
            sharedMobSoundFilter,
            sharedMobSoundVolume,
            sharedCaveSounds,
            lavaDamageMode,
            underwaterBreathMode,
            dotDamageMode,
            comunism,
            friendlyPets,
            excludeCreative,
            wipeCreative,
            randomDeathLoot,
            hungerWeight,
            xpWeight,
            affinity,
            syncEffects,
            syncAdvancements,
            (syncedInventorySlotsMask & HiveMindConfig.HOTBAR_SLOT_MASK) != 0L,
            syncHelmet,
            syncChestplate,
            syncLeggings,
            syncBoots,
            syncMainHand,
            syncOffHand,
            sharedStorage,
            invitePermission,
            syncedInventorySlotsMask
        ).sanitized();

        return new ParsedConfig(
            settings,
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            showKofiButton,
            humorousDeathMessages,
            invalidAffinityResetPending,
            resaveNeeded
        );
    }

    public static Properties toProperties(HiveSettings settings, boolean visitorTutorialToasts) {
        return toProperties(
            settings,
            visitorTutorialToasts,
            HiveMindConfig.DEFAULT_WORLD_HIVE_NAME,
            DefaultHiveJoinMode.EVERYONE,
            "",
            true,
            true,
            false
        );
    }

    public static Properties toProperties(
        HiveSettings settings,
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive
    ) {
        return toProperties(
            settings,
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            true,
            false
        );
    }

    public static Properties toProperties(
        HiveSettings settings,
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton
    ) {
        return toProperties(
            settings,
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            showKofiButton,
            false
        );
    }

    public static Properties toProperties(
        HiveSettings settings,
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton,
        boolean humorousDeathMessages
    ) {
        HiveSettings s = settings != null ? settings.sanitized() : HiveSettings.defaults();
        Properties props = new Properties();
        props.setProperty(HiveMindConfig.KEY_SHARED_KNOCKBACK, Boolean.toString(s.sharedKnockback()));
        props.setProperty(HiveMindConfig.KEY_SHARED_ENDER_PEARL, Boolean.toString(s.sharedEnderPearl()));
        props.setProperty(HiveMindConfig.KEY_SHARED_PORTALS, Boolean.toString(s.sharedPortals()));
        props.setProperty(HiveMindConfig.KEY_UNDERWATER_MUFFLE, Boolean.toString(s.underwaterMuffle()));
        props.setProperty(HiveMindConfig.KEY_SHARED_MOB_SOUNDS, Boolean.toString(s.sharedMobSounds()));
        props.setProperty(HiveMindConfig.KEY_SHARED_MOB_SOUND_FILTER, s.sharedMobSoundFilter().configValue());
        props.setProperty(HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME, Integer.toString(s.sharedMobSoundVolume()));
        props.setProperty(HiveMindConfig.KEY_SHARED_CAVE_SOUNDS, Boolean.toString(s.sharedCaveSounds()));
        props.setProperty(HiveMindConfig.KEY_LAVA_DAMAGE_MODE, s.lavaDamageMode().configValue());
        props.setProperty(HiveMindConfig.KEY_UNDERWATER_BREATH_MODE, s.underwaterBreathMode().configValue());
        props.setProperty(HiveMindConfig.KEY_DOT_DAMAGE_MODE, s.dotDamageMode().configValue());
        props.setProperty(HiveMindConfig.KEY_COMUNISM, Boolean.toString(s.comunism()));
        props.setProperty(HiveMindConfig.KEY_FRIENDLY_PETS, Boolean.toString(s.friendlyPets()));
        props.setProperty(HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH, Boolean.toString(s.excludeCreativeFromDeath()));
        props.setProperty(HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH, Boolean.toString(s.wipeCreativeInventoryOnDeath()));
        props.setProperty(HiveMindConfig.KEY_RANDOM_DEATH_LOOT, Boolean.toString(s.randomDeathLoot()));
        props.setProperty(HiveMindConfig.KEY_HUNGER_WEIGHT, Float.toString(s.hungerWeight()));
        props.setProperty(HiveMindConfig.KEY_XP_WEIGHT, Float.toString(s.xpWeight()));
        props.setProperty(HiveMindConfig.KEY_AFFINITY, Integer.toString(s.affinity()));
        props.setProperty(HiveMindConfig.KEY_SYNC_EFFECTS, Boolean.toString(s.syncEffects()));
        props.setProperty(HiveMindConfig.KEY_SYNC_ADVANCEMENTS, Boolean.toString(s.syncAdvancements()));
        props.setProperty(HiveMindConfig.KEY_SYNC_HOTBAR, Boolean.toString(s.syncHotbar()));
        props.setProperty(HiveMindConfig.KEY_SYNCED_INVENTORY_SLOTS, HiveSettings.formatSlotMask(s.syncedInventorySlotsMask()));
        props.setProperty(HiveMindConfig.KEY_SYNC_HELMET, Boolean.toString(s.syncHelmet()));
        props.setProperty(HiveMindConfig.KEY_SYNC_CHESTPLATE, Boolean.toString(s.syncChestplate()));
        props.setProperty(HiveMindConfig.KEY_SYNC_LEGGINGS, Boolean.toString(s.syncLeggings()));
        props.setProperty(HiveMindConfig.KEY_SYNC_BOOTS, Boolean.toString(s.syncBoots()));
        props.setProperty(HiveMindConfig.KEY_SYNC_MAIN_HAND, Boolean.toString(s.syncMainHand()));
        props.setProperty(HiveMindConfig.KEY_SYNC_OFF_HAND, Boolean.toString(s.syncOffHand()));
        props.setProperty(HiveMindConfig.KEY_SHARED_STORAGE, Boolean.toString(s.sharedStorage()));
        props.setProperty(HiveMindConfig.KEY_INVITE_PERMISSION, s.invitePermission().configValue());
        props.setProperty(HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS, Boolean.toString(visitorTutorialToasts));
        props.setProperty(HiveMindConfig.KEY_DEFAULT_HIVE_NAME, HiveMindConfig.sanitizeDefaultHiveName(defaultHiveName));
        props.setProperty(
            HiveMindConfig.KEY_DEFAULT_HIVE_JOIN_MODE,
            (defaultHiveJoinMode != null ? defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE).configValue()
        );
        props.setProperty(HiveMindConfig.KEY_DEFAULT_HIVE_MEMBERS, HiveMindConfig.sanitizeDefaultHiveMembers(defaultHiveMembers));
        props.setProperty(HiveMindConfig.KEY_ALLOW_NO_HIVE, Boolean.toString(allowNoHive));
        props.setProperty(HiveMindConfig.KEY_SHOW_KOFI_BUTTON, Boolean.toString(showKofiButton));
        props.setProperty(HiveMindConfig.KEY_HUMOROUS_DEATH_MESSAGES, Boolean.toString(humorousDeathMessages));
        return props;
    }

    public static SaveResult saveProperties(Path path, Properties props) {
        Path normalized = path.toAbsolutePath();
        Path parent = normalized.getParent();
        Path tempFile = null;
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tempFile = parent != null
                ? Files.createTempFile(parent, normalized.getFileName().toString() + ".", ".tmp")
                : Files.createTempFile(normalized.getFileName().toString() + ".", ".tmp");

            try (FileChannel channel = FileChannel.open(tempFile, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                OutputStream out = Channels.newOutputStream(channel);
                props.store(out, FILE_COMMENTS);
                out.flush();
                channel.force(true);
            }

            if (Files.exists(normalized) && Files.isRegularFile(normalized)) {
                Files.copy(normalized, getBackupPath(normalized), StandardCopyOption.REPLACE_EXISTING);
            }

            try {
                Files.move(tempFile, normalized, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException | AccessDeniedException atomicFailure) {
                try {
                    Files.move(tempFile, normalized, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException fallbackFailure) {
                    fallbackFailure.addSuppressed(atomicFailure);
                    throw fallbackFailure;
                }
            }
            return new SaveResult(true, null);
        } catch (IOException e) {
            String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            HiveMindMod.LOGGER.warn("Failed to save config at {}", normalized, e);
            return new SaveResult(false, message);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Restores the last known-good backup without replacing that backup with the corrupt primary file. */
    public static SaveResult restoreBackup(Path configPath) {
        Path normalized = configPath.toAbsolutePath();
        Path backup = getBackupPath(normalized);
        Path parent = normalized.getParent();
        Path tempFile = null;
        try {
            if (!Files.isRegularFile(backup)) {
                return new SaveResult(false, "Backup does not exist: " + backup);
            }
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tempFile = parent != null
                ? Files.createTempFile(parent, normalized.getFileName().toString() + ".restore.", ".tmp")
                : Files.createTempFile(normalized.getFileName().toString() + ".restore.", ".tmp");
            Files.copy(backup, tempFile, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(tempFile, normalized, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException | AccessDeniedException atomicFailure) {
                Files.move(tempFile, normalized, StandardCopyOption.REPLACE_EXISTING);
            }
            return new SaveResult(true, null);
        } catch (IOException e) {
            String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            HiveMindMod.LOGGER.warn("Failed to restore config backup {} to {}", backup, normalized, e);
            return new SaveResult(false, message);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static boolean parseBoolean(Properties props, String key, boolean defaultValue) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return defaultValue;
        }
        String trimmed = raw.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        throw new IllegalArgumentException("Invalid boolean for " + key + ": " + raw);
    }

    private static float parseWeight(String raw, float min, float max) {
        try {
            float parsed = Float.parseFloat(raw.trim());
            if (!Float.isFinite(parsed) || parsed < min || parsed > max) {
                throw new IllegalArgumentException("Weight out of range " + min + ".." + max + ": " + raw);
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid weight: " + raw, e);
        }
    }

    private static boolean isValidAffinityRaw(String raw) {
        try {
            double parsed = Double.parseDouble(raw.trim());
            return Double.isFinite(parsed)
                && parsed >= HiveMindConfig.MIN_AFFINITY
                && parsed <= HiveMindConfig.MAX_AFFINITY;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static int parsePercent(String raw, int defaultValue, int min, int max) {
        if (raw == null) {
            return defaultValue;
        }
        try {
            double parsed = Double.parseDouble(raw.trim());
            if (!Double.isFinite(parsed) || parsed < min || parsed > max) {
                throw new IllegalArgumentException("Percentage out of range " + min + ".." + max + ": " + raw);
            }
            return (int) Math.round(parsed);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid percentage: " + raw, e);
        }
    }
}
