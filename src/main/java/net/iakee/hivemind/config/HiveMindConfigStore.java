package net.iakee.hivemind.config;

import net.fabricmc.loader.api.FabricLoader;
import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.config.HiveMindConfig.MobSoundFilter;
import net.iakee.hivemind.config.HiveMindConfig.MultiMemberScalingMode;
import net.iakee.hivemind.config.HiveMindConfig.ReloadResult;
import net.iakee.hivemind.config.HiveMindConfig.ReloadStatus;
import net.iakee.hivemind.config.HiveMindConfig.SlotSyncState;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Thread-safe configuration state holder backed by an immutable {@code volatile} snapshot.
 * Readers observe consistent settings without locking or allocation, while writes serialize per instance.
 *
 * <p>The running mod uses exactly one instance, exposed through {@link HiveMindConfig#defaultStore()}.
 * Extra instances bound to a custom {@link Path} exist only for unit-testing load/save/parse behaviour in
 * isolation; server services and {@code HiveMind} always read the default store.
 */
public final class HiveMindConfigStore {
    private record State(
        HiveSettings settings,
        SlotSyncState slotSyncState,
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton,
        boolean invalidAffinityResetPending
    ) {
        static final State DEFAULTS = from(
            HiveSettings.defaults(),
            true,
            HiveMindConfig.DEFAULT_WORLD_HIVE_NAME,
            DefaultHiveJoinMode.EVERYONE,
            "",
            true,
            true,
            false
        );

        static State from(
            HiveSettings settings,
            boolean visitorTutorialToasts,
            String defaultHiveName,
            DefaultHiveJoinMode defaultHiveJoinMode,
            String defaultHiveMembers,
            boolean allowNoHive,
            boolean showKofiButton,
            boolean invalidAffinityResetPending
        ) {
            HiveSettings clean = settings != null ? settings.sanitized() : HiveSettings.defaults();
            return new State(
                clean,
                clean.slotSyncState(),
                visitorTutorialToasts,
                HiveMindConfig.sanitizeDefaultHiveName(defaultHiveName),
                defaultHiveJoinMode != null ? defaultHiveJoinMode : DefaultHiveJoinMode.EVERYONE,
                HiveMindConfig.sanitizeDefaultHiveMembers(defaultHiveMembers),
                allowNoHive,
                showKofiButton,
                invalidAffinityResetPending
            );
        }

        State withSettings(HiveSettings next) {
            return from(
                next,
                this.visitorTutorialToasts,
                this.defaultHiveName,
                this.defaultHiveJoinMode,
                this.defaultHiveMembers,
                this.allowNoHive,
                this.showKofiButton,
                this.invalidAffinityResetPending
            );
        }
    }

    private final Supplier<Path> pathSupplier;
    private volatile State state = State.DEFAULTS;
    private volatile boolean loadedOnce = false;
    private volatile boolean humorousDeathMessages = false;
    private volatile @Nullable String lastSaveErrorMessage = null;

    public HiveMindConfigStore(Path configPath) {
        this(() -> configPath);
    }

    public HiveMindConfigStore(Supplier<Path> pathSupplier) {
        this.pathSupplier = pathSupplier;
    }

    public static HiveMindConfigStore forFabricDefaultPath() {
        return new HiveMindConfigStore(() -> FabricLoader.getInstance().getConfigDir().resolve(HiveMindConfig.FILE_NAME));
    }

    public Path getConfigPath() {
        return this.pathSupplier.get();
    }

    public @Nullable String getLastSaveErrorMessage() {
        return this.lastSaveErrorMessage;
    }

    public HiveSettings toHiveSettings() {
        return this.state.settings();
    }

    public SlotSyncState getSlotSyncState() {
        return this.state.slotSyncState();
    }

    public boolean isVisitorTutorialToastsEnabled() {
        return this.state.visitorTutorialToasts();
    }

    public String getDefaultHiveName() {
        return this.state.defaultHiveName();
    }

    public DefaultHiveJoinMode getDefaultHiveJoinMode() {
        return this.state.defaultHiveJoinMode();
    }

    public String getDefaultHiveMembers() {
        return this.state.defaultHiveMembers();
    }

    public boolean isAllowNoHiveEnabled() {
        return this.state.allowNoHive();
    }

    public boolean isShowKofiButtonEnabled() {
        return this.state.showKofiButton();
    }

    public boolean areHumorousDeathMessagesEnabled() {
        return this.humorousDeathMessages;
    }

    public boolean isPlayerInDefaultHiveRoster(java.util.UUID playerUuid, @Nullable String playerName) {
        String raw = this.state.defaultHiveMembers();
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String uuidStr = playerUuid != null ? playerUuid.toString() : null;
        for (String token : raw.split("[,;\\n]+")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (playerName != null && trimmed.equalsIgnoreCase(playerName)) {
                return true;
            }
            if (uuidStr != null && trimmed.equalsIgnoreCase(uuidStr)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void load() {
        loadFromPath(getConfigPath(), false, null);
    }

    public synchronized void reloadWithSlotTransition(@Nullable Consumer<SlotSyncState> beforeApply) {
        reloadWithResult(beforeApply);
    }

    public synchronized ReloadResult reloadWithResult(@Nullable Consumer<SlotSyncState> beforeApply) {
        return loadFromPath(getConfigPath(), true, beforeApply);
    }

    public synchronized ReloadResult loadFromPath(
        Path path,
        boolean isReload,
        @Nullable Consumer<SlotSyncState> beforeApply
    ) {
        if (!Files.exists(path)) {
            State defaults = State.DEFAULTS;
            if (beforeApply != null) {
                beforeApply.accept(defaults.slotSyncState());
            }
            this.state = defaults;
            this.humorousDeathMessages = false;
            this.loadedOnce = true;
            if (!saveToPath(path)) {
                return new ReloadResult(ReloadStatus.FAILED_APPLIED_NOT_PERSISTED, this.lastSaveErrorMessage);
            }
            return new ReloadResult(ReloadStatus.CREATED_DEFAULTS, null);
        }

        HiveMindConfigStorage.ParsedConfig parsed;
        boolean loadedFromBackup = false;
        @Nullable String recoveryWarning = null;
        try {
            Properties props = HiveMindConfigStorage.loadProperties(path);
            parsed = HiveMindConfigStorage.parse(props);
        } catch (IOException | IllegalArgumentException e) {
            if (!isReload && !this.loadedOnce) {
                Path backupPath = HiveMindConfigStorage.getBackupPath(path);
                try {
                    parsed = HiveMindConfigStorage.parse(HiveMindConfigStorage.loadProperties(backupPath));
                    loadedFromBackup = true;
                    HiveMindConfigStorage.SaveResult restored = HiveMindConfigStorage.restoreBackup(path);
                    recoveryWarning = restored.success() ? null : restored.errorMessage();
                    HiveMindMod.LOGGER.warn("Failed to load config at {}; recovered from {}", path, backupPath, e);
                } catch (IOException | IllegalArgumentException backupFailure) {
                    backupFailure.addSuppressed(e);
                    this.state = State.DEFAULTS;
                    this.humorousDeathMessages = false;
                    this.loadedOnce = true;
                    HiveMindMod.LOGGER.warn("Failed to load config or backup at {}; using defaults", path, backupFailure);
                    return new ReloadResult(ReloadStatus.FAILED_USING_DEFAULTS, backupFailure.getMessage());
                }
            } else {
                HiveMindMod.LOGGER.warn("Failed to reload config at {}; keeping active in-memory settings", path, e);
                return new ReloadResult(ReloadStatus.FAILED_KEPT_PREVIOUS, e.getMessage());
            }
        }

        State nextState = State.from(
            parsed.settings(),
            parsed.visitorTutorialToasts(),
            parsed.defaultHiveName(),
            parsed.defaultHiveJoinMode(),
            parsed.defaultHiveMembers(),
            parsed.allowNoHive(),
            parsed.showKofiButton(),
            parsed.invalidAffinityResetPending()
        );
        if (beforeApply != null) {
            beforeApply.accept(nextState.slotSyncState());
        }
        this.state = nextState;
        this.humorousDeathMessages = parsed.humorousDeathMessages();
        this.loadedOnce = true;
        if (parsed.resaveNeeded() && !saveToPath(path)) {
            return new ReloadResult(ReloadStatus.FAILED_APPLIED_NOT_PERSISTED, this.lastSaveErrorMessage);
        }
        return new ReloadResult(loadedFromBackup ? ReloadStatus.LOADED_FROM_BACKUP : ReloadStatus.LOADED, recoveryWarning);
    }

    public synchronized boolean resetToDefaults() {
        this.state = State.DEFAULTS;
        this.humorousDeathMessages = false;
        return save();
    }

    public synchronized void resetLoadedStateForTests() {
        this.state = State.DEFAULTS;
        this.humorousDeathMessages = false;
        this.loadedOnce = false;
        this.lastSaveErrorMessage = null;
    }

    public synchronized boolean consumeInvalidAffinityResetPending() {
        State current = this.state;
        if (!current.invalidAffinityResetPending()) {
            return false;
        }
        this.state = State.from(
            current.settings(),
            current.visitorTutorialToasts(),
            current.defaultHiveName(),
            current.defaultHiveJoinMode(),
            current.defaultHiveMembers(),
            current.allowNoHive(),
            current.showKofiButton(),
            false
        );
        return true;
    }

    public synchronized boolean save() {
        return saveToPath(getConfigPath());
    }

    public synchronized boolean saveToPath(Path path) {
        State current = this.state;
        Properties props = HiveMindConfigStorage.toProperties(
            current.settings(),
            current.visitorTutorialToasts(),
            current.defaultHiveName(),
            current.defaultHiveJoinMode(),
            current.defaultHiveMembers(),
            current.allowNoHive(),
            current.showKofiButton(),
            this.humorousDeathMessages
        );
        HiveMindConfigStorage.SaveResult result = HiveMindConfigStorage.saveProperties(path, props);
        this.lastSaveErrorMessage = result.errorMessage();
        return result.success();
    }

    public synchronized boolean setVisitorTutorialToasts(boolean enabled) {
        State current = this.state;
        if (current.visitorTutorialToasts() == enabled && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = State.from(
            current.settings(),
            enabled,
            current.defaultHiveName(),
            current.defaultHiveJoinMode(),
            current.defaultHiveMembers(),
            current.allowNoHive(),
            current.showKofiButton(),
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean setDefaultHiveName(String name) {
        String clean = HiveMindConfig.sanitizeDefaultHiveName(name);
        State current = this.state;
        if (current.defaultHiveName().equals(clean) && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = State.from(
            current.settings(),
            current.visitorTutorialToasts(),
            clean,
            current.defaultHiveJoinMode(),
            current.defaultHiveMembers(),
            current.allowNoHive(),
            current.showKofiButton(),
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean setDefaultHiveJoinMode(DefaultHiveJoinMode mode) {
        DefaultHiveJoinMode clean = mode != null ? mode : DefaultHiveJoinMode.EVERYONE;
        State current = this.state;
        if (current.defaultHiveJoinMode() == clean && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = State.from(
            current.settings(),
            current.visitorTutorialToasts(),
            current.defaultHiveName(),
            clean,
            current.defaultHiveMembers(),
            current.allowNoHive(),
            current.showKofiButton(),
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean setDefaultHiveMembers(String members) {
        String clean = HiveMindConfig.sanitizeDefaultHiveMembers(members);
        State current = this.state;
        if (current.defaultHiveMembers().equals(clean) && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = State.from(
            current.settings(),
            current.visitorTutorialToasts(),
            current.defaultHiveName(),
            current.defaultHiveJoinMode(),
            clean,
            current.allowNoHive(),
            current.showKofiButton(),
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean setAllowNoHive(boolean enabled) {
        State current = this.state;
        if (current.allowNoHive() == enabled && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = State.from(
            current.settings(),
            current.visitorTutorialToasts(),
            current.defaultHiveName(),
            current.defaultHiveJoinMode(),
            current.defaultHiveMembers(),
            enabled,
            current.showKofiButton(),
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean setShowKofiButton(boolean enabled) {
        State current = this.state;
        if (current.showKofiButton() == enabled && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = State.from(
            current.settings(),
            current.visitorTutorialToasts(),
            current.defaultHiveName(),
            current.defaultHiveJoinMode(),
            current.defaultHiveMembers(),
            current.allowNoHive(),
            enabled,
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean applyWorldHiveConfig(
        boolean visitorTutorialToasts,
        String defaultHiveName,
        DefaultHiveJoinMode defaultHiveJoinMode,
        String defaultHiveMembers,
        boolean allowNoHive,
        boolean showKofiButton
    ) {
        State current = this.state;
        this.state = State.from(
            current.settings(),
            visitorTutorialToasts,
            defaultHiveName,
            defaultHiveJoinMode,
            defaultHiveMembers,
            allowNoHive,
            showKofiButton,
            current.invalidAffinityResetPending()
        );
        return save();
    }

    public synchronized boolean applyHiveSettings(HiveSettings settings) {
        this.state = this.state.withSettings(settings);
        return save();
    }

    public synchronized boolean setBooleanSetting(String key, boolean enabled) {
        return setBooleanSettingWithTransition(key, enabled, null);
    }

    public synchronized boolean setBooleanSettingWithTransition(
        String key,
        boolean enabled,
        @Nullable Consumer<SlotSyncState> beforeCommit
    ) {
        if (HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS.equals(key)) {
            if (beforeCommit != null) {
                beforeCommit.accept(this.state.slotSyncState());
            }
            return setVisitorTutorialToasts(enabled);
        }
        if (HiveMindConfig.KEY_ALLOW_NO_HIVE.equals(key)) {
            if (beforeCommit != null) {
                beforeCommit.accept(this.state.slotSyncState());
            }
            return setAllowNoHive(enabled);
        }
        if (HiveMindConfig.KEY_SHOW_KOFI_BUTTON.equals(key)) {
            if (beforeCommit != null) {
                beforeCommit.accept(this.state.slotSyncState());
            }
            return setShowKofiButton(enabled);
        }
        HiveSettings currentSettings = this.state.settings();
        HiveSettings nextSettings = currentSettings.withBooleanSetting(key, enabled);
        if (nextSettings == currentSettings && !isKnownBooleanSettingKey(key)) {
            throw new IllegalArgumentException("Unknown boolean Hive Mind setting key: " + key);
        }
        if (beforeCommit != null) {
            beforeCommit.accept(nextSettings.slotSyncState());
        }
        return updateSettings(ignored -> nextSettings);
    }

    public synchronized boolean setSyncedInventorySlotsMask(long mask) {
        return updateSettings(s -> s.withSyncedInventorySlotsMask(mask));
    }

    public synchronized boolean setSlotSyncStateWithTransition(
        SlotSyncState slotSync,
        @Nullable Consumer<SlotSyncState> beforeCommit
    ) {
        HiveSettings currentSettings = this.state.settings();
        HiveSettings nextSettings = currentSettings.withSlotSyncState(slotSync).sanitized();
        if (beforeCommit != null) {
            beforeCommit.accept(nextSettings.slotSyncState());
        }
        return updateSettings(ignored -> nextSettings);
    }

    public synchronized boolean setInvitePermission(HiveInvitePermission permission) {
        return updateSettings(s -> s.withInvitePermission(permission));
    }

    public synchronized boolean setSharedMobSoundFilter(MobSoundFilter filter) {
        return updateSettings(s -> s.withSharedMobSoundFilter(filter));
    }

    public synchronized boolean setSharedMobSoundVolumePercent(int percent) {
        return updateSettings(s -> s.withSharedMobSoundVolume(percent));
    }

    public synchronized boolean setLavaDamageMode(MultiMemberScalingMode mode) {
        return updateSettings(s -> s.withLavaDamageMode(mode));
    }

    public synchronized boolean setUnderwaterBreathMode(MultiMemberScalingMode mode) {
        return updateSettings(s -> s.withUnderwaterBreathMode(mode));
    }

    public synchronized boolean setDotDamageMode(MultiMemberScalingMode mode) {
        return updateSettings(s -> s.withDotDamageMode(mode));
    }

    public synchronized boolean setHungerWeight(float weight) {
        return updateSettings(s -> s.withHungerWeight(weight));
    }

    public synchronized boolean setXpWeight(float weight) {
        return updateSettings(s -> s.withXpWeight(weight));
    }

    public synchronized boolean setAffinityPercent(int percent) {
        return updateSettings(s -> s.withAffinity(percent));
    }

    private boolean updateSettings(UnaryOperator<HiveSettings> updater) {
        State current = this.state;
        HiveSettings next = updater.apply(current.settings()).sanitized();
        if (next.equals(current.settings()) && Files.exists(getConfigPath())) {
            return true;
        }
        this.state = current.withSettings(next);
        return save();
    }

    private static boolean isKnownBooleanSettingKey(String key) {
        return switch (key) {
            case HiveMindConfig.KEY_SHARED_KNOCKBACK,
                 HiveMindConfig.KEY_SHARED_ENDER_PEARL,
                 HiveMindConfig.KEY_SHARED_PORTALS,
                 HiveMindConfig.KEY_UNDERWATER_MUFFLE,
                 HiveMindConfig.KEY_SHARED_MOB_SOUNDS,
                 HiveMindConfig.KEY_SHARED_CAVE_SOUNDS,
                 HiveMindConfig.KEY_COMUNISM,
                 HiveMindConfig.KEY_FRIENDLY_PETS,
                 HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH,
                 HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH,
                 HiveMindConfig.KEY_RANDOM_DEATH_LOOT,
                 HiveMindConfig.KEY_SYNC_EFFECTS,
                 HiveMindConfig.KEY_SYNC_ADVANCEMENTS,
                 HiveMindConfig.KEY_SYNC_HOTBAR,
                 HiveMindConfig.KEY_SYNC_HELMET,
                 HiveMindConfig.KEY_SYNC_CHESTPLATE,
                 HiveMindConfig.KEY_SYNC_LEGGINGS,
                 HiveMindConfig.KEY_SYNC_BOOTS,
                 HiveMindConfig.KEY_SYNC_MAIN_HAND,
                 HiveMindConfig.KEY_SYNC_OFF_HAND,
                 HiveMindConfig.KEY_SHARED_STORAGE,
                 HiveMindConfig.KEY_VISITOR_TUTORIAL_TOASTS,
                 HiveMindConfig.KEY_ALLOW_NO_HIVE,
                 HiveMindConfig.KEY_SHOW_KOFI_BUTTON -> true;
            default -> false;
        };
    }
}
