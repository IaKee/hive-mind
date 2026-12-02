package net.iakee.hivemind.config;

import net.iakee.hivemind.HiveMindMod;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Static facade for the default Hive Mind configuration store.
 * Runtime state, immutable snapshot reads, and persistence live in {@link HiveMindConfigStore}
 * and {@link HiveMindConfigStorage} so isolated stores can run without sharing mutable global state.
 */
public final class HiveMindConfig {
    static final String FILE_NAME = HiveMindMod.MOD_ID + ".properties";
    public static final String KEY_SHARED_KNOCKBACK = "sharedKnockback";
    public static final String KEY_SHARED_ENDER_PEARL = "sharedEnderPearl";
    public static final String KEY_SHARED_PORTALS = "sharedPortals";
    public static final String KEY_UNDERWATER_MUFFLE = "underwaterMuffle";
    public static final String KEY_SHARED_MOB_SOUNDS = "sharedMobSounds";
    public static final String KEY_SHARED_MOB_SOUND_FILTER = "sharedMobSoundFilter";
    public static final String KEY_SHARED_MOB_SOUND_VOLUME = "sharedMobSoundVolume";
    public static final String KEY_SHARED_CAVE_SOUNDS = "sharedCaveSounds";
    public static final String KEY_LAVA_DAMAGE_MODE = "lavaDamageMode";
    public static final String KEY_UNDERWATER_BREATH_MODE = "underwaterBreathMode";
    public static final String KEY_DOT_DAMAGE_MODE = "dotDamageMode";
    public static final String KEY_COMUNISM = "comunism";
    public static final String KEY_FRIENDLY_PETS = "friendlyPets";
    public static final String KEY_EXCLUDE_CREATIVE_FROM_DEATH = "excludeCreativeFromDeath";
    public static final String KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH = "wipeCreativeInventoryOnDeath";
    public static final String KEY_RANDOM_DEATH_LOOT = "randomDeathLoot";
    public static final String KEY_HUNGER_WEIGHT = "hungerWeight";
    public static final String KEY_XP_WEIGHT = "xpWeight";
    public static final String KEY_AFFINITY = "affinity";
    public static final String KEY_SYNC_EFFECTS = "syncEffects";
    public static final String KEY_SYNC_ADVANCEMENTS = "syncAdvancements";
    public static final String KEY_SYNC_HOTBAR = "syncHotbar";
    public static final String KEY_SYNC_HELMET = "syncHelmet";
    public static final String KEY_SYNC_CHESTPLATE = "syncChestplate";
    public static final String KEY_SYNC_LEGGINGS = "syncLeggings";
    public static final String KEY_SYNC_BOOTS = "syncBoots";
    public static final String KEY_SYNC_MAIN_HAND = "syncMainHand";
    public static final String KEY_SYNC_OFF_HAND = "syncOffHand";
    public static final String KEY_SYNCED_INVENTORY_SLOTS = "syncedInventorySlots";
    public static final String KEY_SHARED_STORAGE = "sharedStorage";

    public static final int INVENTORY_SLOT_COUNT = 36;
    public static final int HOTBAR_SLOT_COUNT = 9;
    public static final long HOTBAR_SLOT_MASK = (1L << HOTBAR_SLOT_COUNT) - 1L;
    public static final long ALL_INVENTORY_SLOTS_MASK = (1L << INVENTORY_SLOT_COUNT) - 1L;
    public static final long MAIN_INVENTORY_SLOT_MASK = ALL_INVENTORY_SLOTS_MASK ^ HOTBAR_SLOT_MASK;
    public static final String KEY_INVITE_PERMISSION = "invitePermission";
    public static final String KEY_VISITOR_TUTORIAL_TOASTS = "visitorTutorialToasts";
    public static final String KEY_DEFAULT_HIVE_NAME = "defaultHiveName";
    public static final String KEY_DEFAULT_HIVE_JOIN_MODE = "defaultHiveJoinMode";
    public static final String KEY_DEFAULT_HIVE_MEMBERS = "defaultHiveMembers";
    public static final String KEY_ALLOW_NO_HIVE = "allowNoHive";
    public static final String KEY_SHOW_KOFI_BUTTON = "showKofiButton";
    public static final String KEY_HUMOROUS_DEATH_MESSAGES = "humorousDeathMessages";

    /** Blank means auto-use the server/world's level name for the global Hive. */
    public static final String DEFAULT_WORLD_HIVE_NAME = "";
    public static final int MAX_DEFAULT_HIVE_NAME_LENGTH = 32;

    public static final float MIN_HUNGER_WEIGHT = 0.0F;
    public static final float MAX_HUNGER_WEIGHT = 100.0F;
    public static final float MIN_XP_WEIGHT = 0.0F;
    public static final float MAX_XP_WEIGHT = 100.0F;
    public static final int MIN_AFFINITY = 0;
    public static final int MAX_AFFINITY = 100;
    public static final int MIN_SHARED_MOB_SOUND_VOLUME = 0;
    public static final int MAX_SHARED_MOB_SOUND_VOLUME = 100;

    public enum MobSoundFilter {
        ALL("all", "hivemind.settings.shared_mob_sound_filter.all"),
        HOSTILE("hostile", "hivemind.settings.shared_mob_sound_filter.hostile"),
        NEUTRAL("neutral", "hivemind.settings.shared_mob_sound_filter.neutral"),
        NONE("none", "hivemind.settings.shared_mob_sound_filter.none");

        private final String configValue;
        private final String translationKey;

        MobSoundFilter(String configValue, String translationKey) {
            this.configValue = configValue;
            this.translationKey = translationKey;
        }

        public String configValue() {
            return this.configValue;
        }

        public String translationKey() {
            return this.translationKey;
        }

        public boolean matches(SoundSource source) {
            return switch (this) {
                case ALL -> source == SoundSource.HOSTILE || source == SoundSource.NEUTRAL;
                case HOSTILE -> source == SoundSource.HOSTILE;
                case NEUTRAL -> source == SoundSource.NEUTRAL;
                case NONE -> false;
            };
        }

        public static MobSoundFilter fromString(String raw) {
            if (raw == null) {
                return ALL;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            for (MobSoundFilter value : values()) {
                if (value.configValue.equals(normalized)) {
                    return value;
                }
            }
            return ALL;
        }

        static MobSoundFilter parseConfigValue(String raw) {
            if (raw == null) {
                return ALL;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            for (MobSoundFilter value : values()) {
                if (value.configValue.equals(normalized)) {
                    return value;
                }
            }
            throw new IllegalArgumentException("Invalid " + KEY_SHARED_MOB_SOUND_FILTER + ": " + raw);
        }
    }

    public enum MultiMemberScalingMode {
        CAP_1X("1x", "hivemind.settings.scaling_mode.1x"),
        MULTIPLICATIVE("nx", "hivemind.settings.scaling_mode.nx");

        private final String configValue;
        private final String translationKey;

        MultiMemberScalingMode(String configValue, String translationKey) {
            this.configValue = configValue;
            this.translationKey = translationKey;
        }

        public String configValue() {
            return this.configValue;
        }

        public String translationKey() {
            return this.translationKey;
        }

        public boolean isCapped1x() {
            return this == CAP_1X;
        }

        public static MultiMemberScalingMode fromString(String raw) {
            if (raw == null) {
                return CAP_1X;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            return switch (normalized) {
                case "nx", "multiplicative", "multi", "unbounded", "false" -> MULTIPLICATIVE;
                default -> CAP_1X;
            };
        }

        static MultiMemberScalingMode parseConfigValue(String key, String raw) {
            if (raw == null) {
                return CAP_1X;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            return switch (normalized) {
                case "1x", "cap_1x", "capped", "true" -> CAP_1X;
                case "nx", "multiplicative", "multi", "unbounded", "false" -> MULTIPLICATIVE;
                default -> throw new IllegalArgumentException("Invalid " + key + ": " + raw);
            };
        }
    }

    public enum ReloadStatus {
        LOADED,
        LOADED_FROM_BACKUP,
        CREATED_DEFAULTS,
        FAILED_APPLIED_NOT_PERSISTED,
        FAILED_USING_DEFAULTS,
        FAILED_KEPT_PREVIOUS
    }

    public record ReloadResult(ReloadStatus status, @Nullable String errorMessage) {
        public boolean isSuccess() {
            return this.status == ReloadStatus.LOADED
                || this.status == ReloadStatus.LOADED_FROM_BACKUP
                || this.status == ReloadStatus.CREATED_DEFAULTS;
        }
    }

    public record SlotSyncState(
        long syncedInventorySlotsMask,
        boolean syncMainHand,
        boolean syncOffHand,
        boolean syncHelmet,
        boolean syncChestplate,
        boolean syncLeggings,
        boolean syncBoots
    ) {
        public static final SlotSyncState DEFAULTS = new SlotSyncState(ALL_INVENTORY_SLOTS_MASK, false, false, true, true, true, true);
        public static final SlotSyncState ALL_SYNCED = new SlotSyncState(ALL_INVENTORY_SLOTS_MASK, true, true, true, true, true, true);

        public SlotSyncState {
            syncedInventorySlotsMask &= ALL_INVENTORY_SLOTS_MASK;
        }

        public SlotSyncState(
            boolean syncHotbar,
            boolean syncMainHand,
            boolean syncOffHand,
            boolean syncHelmet,
            boolean syncChestplate,
            boolean syncLeggings,
            boolean syncBoots
        ) {
            this(
                syncHotbar ? ALL_INVENTORY_SLOTS_MASK : MAIN_INVENTORY_SLOT_MASK,
                syncMainHand,
                syncOffHand,
                syncHelmet,
                syncChestplate,
                syncLeggings,
                syncBoots
            );
        }

        public boolean syncHotbar() {
            return (this.syncedInventorySlotsMask & HOTBAR_SLOT_MASK) != 0L;
        }

        public boolean isAnyHotbarSlotSynced() {
            return (this.syncedInventorySlotsMask & HOTBAR_SLOT_MASK) != 0L;
        }

        public boolean areAllHotbarSlotsSynced() {
            return (this.syncedInventorySlotsMask & HOTBAR_SLOT_MASK) == HOTBAR_SLOT_MASK;
        }

        public boolean isMainHandSynced() {
            return this.syncMainHand && areAllHotbarSlotsSynced();
        }

        public boolean isInventorySlotSynced(int slot) {
            if (slot < 0 || slot >= INVENTORY_SLOT_COUNT) {
                return true;
            }
            return (this.syncedInventorySlotsMask & (1L << slot)) != 0L;
        }

        public boolean isHotbarSlotSynced(int slot) {
            return isInventorySlotSynced(slot);
        }

        public boolean isEquipmentSlotSynced(EquipmentSlot slot) {
            return switch (slot) {
                case HEAD -> this.syncHelmet;
                case CHEST -> this.syncChestplate;
                case LEGS -> this.syncLeggings;
                case FEET -> this.syncBoots;
                case OFFHAND -> this.syncOffHand;
                case MAINHAND -> isMainHandSynced();
                default -> true;
            };
        }

        public SlotSyncState withInventorySlotSynced(int slot, boolean enabled) {
            if (slot < 0 || slot >= INVENTORY_SLOT_COUNT) {
                return this;
            }
            long bit = 1L << slot;
            long nextMask = enabled
                ? (this.syncedInventorySlotsMask | bit)
                : (this.syncedInventorySlotsMask & ~bit);
            return new SlotSyncState(nextMask, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
        }

        public SlotSyncState withHotbarSynced(boolean enabled) {
            long nextMask = enabled
                ? (this.syncedInventorySlotsMask | HOTBAR_SLOT_MASK)
                : (this.syncedInventorySlotsMask & ~HOTBAR_SLOT_MASK);
            return new SlotSyncState(nextMask, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
        }

        public SlotSyncState withMainInventorySynced(boolean enabled) {
            long nextMask = enabled
                ? (this.syncedInventorySlotsMask | MAIN_INVENTORY_SLOT_MASK)
                : (this.syncedInventorySlotsMask & ~MAIN_INVENTORY_SLOT_MASK);
            return new SlotSyncState(nextMask, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
        }

        public SlotSyncState withSyncedInventorySlotsMask(long mask) {
            return new SlotSyncState(mask, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
        }

        public SlotSyncState withSetting(String key, boolean enabled) {
            return switch (key) {
                case KEY_SYNC_HOTBAR -> withHotbarSynced(enabled);
                case KEY_SYNC_MAIN_HAND -> new SlotSyncState(this.syncedInventorySlotsMask, enabled, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
                case KEY_SYNC_OFF_HAND -> new SlotSyncState(this.syncedInventorySlotsMask, this.syncMainHand, enabled, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
                case KEY_SYNC_HELMET -> new SlotSyncState(this.syncedInventorySlotsMask, this.syncMainHand, this.syncOffHand, enabled, this.syncChestplate, this.syncLeggings, this.syncBoots);
                case KEY_SYNC_CHESTPLATE -> new SlotSyncState(this.syncedInventorySlotsMask, this.syncMainHand, this.syncOffHand, this.syncHelmet, enabled, this.syncLeggings, this.syncBoots);
                case KEY_SYNC_LEGGINGS -> new SlotSyncState(this.syncedInventorySlotsMask, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, enabled, this.syncBoots);
                case KEY_SYNC_BOOTS -> new SlotSyncState(this.syncedInventorySlotsMask, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, enabled);
                default -> this;
            };
        }
    }

    /**
     * Process-wide store behind this static facade. Server services, {@code HiveMind#effectiveSettings()}
     * and client screens all read this single instance; it is intentionally not swappable at runtime so
     * no caller can observe a different store than the one the server lifecycle loads and reloads.
     */
    private static final HiveMindConfigStore DEFAULT_STORE = HiveMindConfigStore.forFabricDefaultPath();

    private HiveMindConfig() {
    }

    public static HiveMindConfigStore defaultStore() {
        return DEFAULT_STORE;
    }

    public static Path getConfigPath() {
        return DEFAULT_STORE.getConfigPath();
    }

    public static Path getBackupPath(Path configPath) {
        return HiveMindConfigStorage.getBackupPath(configPath);
    }

    public static void load() {
        DEFAULT_STORE.load();
    }

    public static void reloadWithSlotTransition(Consumer<SlotSyncState> beforeApply) {
        DEFAULT_STORE.reloadWithSlotTransition(beforeApply);
    }

    public static ReloadResult reloadWithResult(@Nullable Consumer<SlotSyncState> beforeApply) {
        return DEFAULT_STORE.reloadWithResult(beforeApply);
    }

    public static ReloadResult loadFromPath(
        Path path,
        boolean isReload,
        @Nullable Consumer<SlotSyncState> beforeApply
    ) {
        return DEFAULT_STORE.loadFromPath(path, isReload, beforeApply);
    }

    public static boolean resetToDefaults() {
        return DEFAULT_STORE.resetToDefaults();
    }

    public static void resetLoadedStateForTests() {
        DEFAULT_STORE.resetLoadedStateForTests();
    }

    public static boolean consumeInvalidAffinityResetPending() {
        return DEFAULT_STORE.consumeInvalidAffinityResetPending();
    }

    public static boolean save() {
        return DEFAULT_STORE.save();
    }

    public static @Nullable String getLastSaveErrorMessage() {
        return DEFAULT_STORE.getLastSaveErrorMessage();
    }

    public static boolean saveToPath(Path path) {
        return DEFAULT_STORE.saveToPath(path);
    }

    public static boolean isVisitorTutorialToastsEnabled() {
        return DEFAULT_STORE.isVisitorTutorialToastsEnabled();
    }

    public static boolean setVisitorTutorialToasts(boolean enabled) {
        return DEFAULT_STORE.setVisitorTutorialToasts(enabled);
    }

    public static String getDefaultHiveName() {
        return DEFAULT_STORE.getDefaultHiveName();
    }

    public static boolean setDefaultHiveName(String name) {
        return DEFAULT_STORE.setDefaultHiveName(name);
    }

    public static DefaultHiveJoinMode getDefaultHiveJoinMode() {
        return DEFAULT_STORE.getDefaultHiveJoinMode();
    }

    public static boolean setDefaultHiveJoinMode(DefaultHiveJoinMode mode) {
        return DEFAULT_STORE.setDefaultHiveJoinMode(mode);
    }

    public static String getDefaultHiveMembers() {
        return DEFAULT_STORE.getDefaultHiveMembers();
    }

    public static boolean setDefaultHiveMembers(String members) {
        return DEFAULT_STORE.setDefaultHiveMembers(members);
    }

    public static boolean isAllowNoHive() {
        return isAllowNoHiveEnabled();
    }

    public static boolean isAllowNoHiveEnabled() {
        return DEFAULT_STORE.isAllowNoHiveEnabled();
    }

    public static boolean setAllowNoHive(boolean enabled) {
        return DEFAULT_STORE.setAllowNoHive(enabled);
    }

    public static boolean isShowKofiButtonEnabled() {
        return DEFAULT_STORE.isShowKofiButtonEnabled();
    }

    public static boolean setShowKofiButton(boolean enabled) {
        return DEFAULT_STORE.setShowKofiButton(enabled);
    }

    public static String resolveDefaultHiveBaseName(net.minecraft.server.@Nullable MinecraftServer server) {
        String configured = getDefaultHiveName();
        if (!configured.isEmpty()) {
            return configured;
        }
        if (server != null && server.getWorldData() != null) {
            String levelName = server.getWorldData().getLevelName();
            if (levelName != null && !levelName.isBlank()) {
                String trimmed = levelName.trim();
                return trimmed.length() > MAX_DEFAULT_HIVE_NAME_LENGTH
                    ? trimmed.substring(0, MAX_DEFAULT_HIVE_NAME_LENGTH)
                    : trimmed;
            }
        }
        return "world";
    }

    public static String formatGlobalHiveDisplayName(@Nullable String baseName) {
        String clean = (baseName == null || baseName.isBlank()) ? "world" : baseName.trim();
        if (clean.toLowerCase(Locale.ROOT).endsWith(" hive")) {
            return clean + " (Global)";
        }
        return clean + " Hive (Global)";
    }

    public static boolean applyWorldHiveConfig(
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive
    ) {
        return applyWorldHiveConfig(
            isVisitorTutorialToastsEnabled(),
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            isShowKofiButtonEnabled()
        );
    }

    public static boolean applyWorldHiveConfig(
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive
    ) {
        return applyWorldHiveConfig(
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            isShowKofiButtonEnabled()
        );
    }

    public static boolean applyWorldHiveConfig(
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton
    ) {
        return DEFAULT_STORE.applyWorldHiveConfig(
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            showKofiButton
        );
    }

    public static boolean isPlayerInDefaultHiveRoster(java.util.UUID playerUuid, @Nullable String playerName) {
        return DEFAULT_STORE.isPlayerInDefaultHiveRoster(playerUuid, playerName);
    }

    public static String sanitizeDefaultHiveName(@Nullable String raw) {
        if (raw == null) {
            return DEFAULT_WORLD_HIVE_NAME;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_WORLD_HIVE_NAME;
        }
        return trimmed.length() > MAX_DEFAULT_HIVE_NAME_LENGTH
            ? trimmed.substring(0, MAX_DEFAULT_HIVE_NAME_LENGTH)
            : trimmed;
    }

    public static String sanitizeDefaultHiveMembers(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return trimmed.length() > 512 ? trimmed.substring(0, 512) : trimmed;
    }

    public static HiveInvitePermission getInvitePermission() {
        return DEFAULT_STORE.toHiveSettings().invitePermission();
    }

    public static boolean setInvitePermission(HiveInvitePermission permission) {
        return DEFAULT_STORE.setInvitePermission(permission);
    }

    public static boolean isSharedKnockbackEnabled() {
        return DEFAULT_STORE.toHiveSettings().sharedKnockback();
    }

    public static boolean setSharedKnockback(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SHARED_KNOCKBACK, enabled);
    }

    public static boolean isSharedEnderPearlEnabled() {
        return DEFAULT_STORE.toHiveSettings().sharedEnderPearl();
    }

    public static boolean setSharedEnderPearl(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SHARED_ENDER_PEARL, enabled);
    }

    public static boolean isSharedPortalsEnabled() {
        return DEFAULT_STORE.toHiveSettings().sharedPortals();
    }

    public static boolean setSharedPortals(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SHARED_PORTALS, enabled);
    }

    public static boolean isUnderwaterMuffleEnabled() {
        return DEFAULT_STORE.toHiveSettings().underwaterMuffle();
    }

    public static boolean setUnderwaterMuffle(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_UNDERWATER_MUFFLE, enabled);
    }

    public static boolean isSharedMobSoundsEnabled() {
        return DEFAULT_STORE.toHiveSettings().sharedMobSounds();
    }

    public static boolean setSharedMobSounds(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SHARED_MOB_SOUNDS, enabled);
    }

    public static MobSoundFilter getSharedMobSoundFilter() {
        return DEFAULT_STORE.toHiveSettings().sharedMobSoundFilter();
    }

    public static boolean setSharedMobSoundFilter(MobSoundFilter filter) {
        return DEFAULT_STORE.setSharedMobSoundFilter(filter);
    }

    public static int getSharedMobSoundVolumePercent() {
        return DEFAULT_STORE.toHiveSettings().sharedMobSoundVolume();
    }

    public static float getSharedMobSoundVolumeFactor() {
        return DEFAULT_STORE.toHiveSettings().sharedMobSoundVolumeFactor();
    }

    public static boolean setSharedMobSoundVolumePercent(int percent) {
        return DEFAULT_STORE.setSharedMobSoundVolumePercent(percent);
    }

    public static boolean isSharedCaveSoundsEnabled() {
        return DEFAULT_STORE.toHiveSettings().sharedCaveSounds();
    }

    public static boolean setSharedCaveSounds(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SHARED_CAVE_SOUNDS, enabled);
    }

    public static MultiMemberScalingMode getLavaDamageMode() {
        return DEFAULT_STORE.toHiveSettings().lavaDamageMode();
    }

    public static boolean isLavaDamageCapped1x() {
        return DEFAULT_STORE.toHiveSettings().isLavaDamageCapped1x();
    }

    public static boolean setLavaDamageMode(MultiMemberScalingMode mode) {
        return DEFAULT_STORE.setLavaDamageMode(mode);
    }

    public static MultiMemberScalingMode getUnderwaterBreathMode() {
        return DEFAULT_STORE.toHiveSettings().underwaterBreathMode();
    }

    public static boolean isUnderwaterBreathCapped1x() {
        return DEFAULT_STORE.toHiveSettings().isUnderwaterBreathCapped1x();
    }

    public static boolean setUnderwaterBreathMode(MultiMemberScalingMode mode) {
        return DEFAULT_STORE.setUnderwaterBreathMode(mode);
    }

    public static MultiMemberScalingMode getDotDamageMode() {
        return DEFAULT_STORE.toHiveSettings().dotDamageMode();
    }

    public static boolean isDotDamageCapped1x() {
        return DEFAULT_STORE.toHiveSettings().isDotDamageCapped1x();
    }

    public static boolean setDotDamageMode(MultiMemberScalingMode mode) {
        return DEFAULT_STORE.setDotDamageMode(mode);
    }

    public static boolean isComunismEnabled() {
        return DEFAULT_STORE.toHiveSettings().comunism();
    }

    public static boolean setComunism(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_COMUNISM, enabled);
    }

    /**
     * Server-file-only release policy switch. Intentionally has no setter exposed to commands or GUIs.
     */
    public static boolean areHumorousDeathMessagesEnabled() {
        return DEFAULT_STORE.areHumorousDeathMessagesEnabled();
    }

    public static boolean isFriendlyPetsEnabled() {
        return DEFAULT_STORE.toHiveSettings().friendlyPets();
    }

    public static boolean setFriendlyPets(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_FRIENDLY_PETS, enabled);
    }

    public static boolean isExcludeCreativeFromDeathEnabled() {
        return DEFAULT_STORE.toHiveSettings().excludeCreativeFromDeath();
    }

    public static boolean setExcludeCreativeFromDeath(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_EXCLUDE_CREATIVE_FROM_DEATH, enabled);
    }

    public static boolean isWipeCreativeInventoryOnDeathEnabled() {
        return DEFAULT_STORE.toHiveSettings().wipeCreativeInventoryOnDeath();
    }

    public static boolean setWipeCreativeInventoryOnDeath(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH, enabled);
    }

    public static boolean isRandomDeathLootEnabled() {
        return DEFAULT_STORE.toHiveSettings().randomDeathLoot();
    }

    public static boolean setRandomDeathLoot(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_RANDOM_DEATH_LOOT, enabled);
    }

    public static float getHungerWeight() {
        return DEFAULT_STORE.toHiveSettings().hungerWeight();
    }

    public static boolean setHungerWeight(float weight) {
        return DEFAULT_STORE.setHungerWeight(weight);
    }

    public static float getXpWeight() {
        return DEFAULT_STORE.toHiveSettings().xpWeight();
    }

    public static boolean setXpWeight(float weight) {
        return DEFAULT_STORE.setXpWeight(weight);
    }

    public static int getAffinityPercent() {
        return DEFAULT_STORE.toHiveSettings().affinity();
    }

    public static float getAffinityFactor() {
        return DEFAULT_STORE.toHiveSettings().affinityFactor();
    }

    public static double getAffinityFactorDouble() {
        return DEFAULT_STORE.toHiveSettings().affinityFactorDouble();
    }

    public static boolean isFullAffinity() {
        return DEFAULT_STORE.toHiveSettings().isFullAffinity();
    }

    public static boolean setAffinityPercent(int percent) {
        return DEFAULT_STORE.setAffinityPercent(percent);
    }

    public static boolean isSyncEffectsEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncEffects();
    }

    public static boolean setSyncEffects(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_EFFECTS, enabled);
    }

    public static boolean isSyncAdvancementsEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncAdvancements();
    }

    public static boolean setSyncAdvancements(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_ADVANCEMENTS, enabled);
    }

    public static boolean isSyncHotbarEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncHotbar();
    }

    public static boolean setSyncHotbar(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_HOTBAR, enabled);
    }

    public static boolean isSyncHelmetEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncHelmet();
    }

    public static boolean setSyncHelmet(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_HELMET, enabled);
    }

    public static boolean isSyncChestplateEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncChestplate();
    }

    public static boolean setSyncChestplate(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_CHESTPLATE, enabled);
    }

    public static boolean isSyncLeggingsEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncLeggings();
    }

    public static boolean setSyncLeggings(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_LEGGINGS, enabled);
    }

    public static boolean isSyncBootsEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncBoots();
    }

    public static boolean setSyncBoots(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_BOOTS, enabled);
    }

    public static boolean isSyncMainHandEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncMainHand();
    }

    public static boolean setSyncMainHand(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_MAIN_HAND, enabled);
    }

    public static boolean isSyncOffHandEnabled() {
        return DEFAULT_STORE.toHiveSettings().syncOffHand();
    }

    public static boolean setSyncOffHand(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SYNC_OFF_HAND, enabled);
    }

    public static boolean isSharedStorageEnabled() {
        return DEFAULT_STORE.toHiveSettings().sharedStorage();
    }

    public static boolean setSharedStorage(boolean enabled) {
        return DEFAULT_STORE.setBooleanSetting(KEY_SHARED_STORAGE, enabled);
    }

    public static SlotSyncState getSlotSyncState() {
        return DEFAULT_STORE.getSlotSyncState();
    }

    public static long getSyncedInventorySlotsMask() {
        return DEFAULT_STORE.toHiveSettings().syncedInventorySlotsMask();
    }

    public static boolean setSyncedInventorySlotsMask(long mask) {
        return DEFAULT_STORE.setSyncedInventorySlotsMask(mask);
    }

    public static boolean setSlotSyncStateWithTransition(
        SlotSyncState slotSync,
        @Nullable Consumer<SlotSyncState> beforeCommit
    ) {
        return DEFAULT_STORE.setSlotSyncStateWithTransition(slotSync, beforeCommit);
    }

    public static HiveSettings toHiveSettings() {
        return DEFAULT_STORE.toHiveSettings();
    }

    public static boolean applyHiveSettings(HiveSettings settings) {
        return DEFAULT_STORE.applyHiveSettings(settings);
    }

    public static boolean setBooleanSettingWithTransition(
        String key,
        boolean enabled,
        Consumer<SlotSyncState> beforeCommit
    ) {
        return DEFAULT_STORE.setBooleanSettingWithTransition(key, enabled, beforeCommit);
    }

    public static boolean isMainHandSynced() {
        return DEFAULT_STORE.toHiveSettings().isMainHandSynced();
    }

    public static boolean isInventorySlotSynced(int slot) {
        return DEFAULT_STORE.toHiveSettings().isInventorySlotSynced(slot);
    }

    public static boolean isHotbarSlotSynced(int slot) {
        return DEFAULT_STORE.toHiveSettings().isHotbarSlotSynced(slot);
    }

    public static boolean isEquipmentSlotSynced(EquipmentSlot slot) {
        return DEFAULT_STORE.toHiveSettings().isEquipmentSlotSynced(slot);
    }
}
