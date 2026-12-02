package net.iakee.hivemind.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveMindConfigTest {
    @TempDir
    Path tempDir;

    @BeforeEach
    @AfterEach
    void resetConfig() {
        HiveMindConfig.resetLoadedStateForTests();
    }

    @Test
    void initialMissingFileCreatesDefaultsAtomically() {
        Path configPath = this.tempDir.resolve("hivemind.properties");
        AtomicBoolean callbackCalled = new AtomicBoolean(false);

        HiveMindConfig.ReloadResult result = HiveMindConfig.loadFromPath(configPath, false, state -> callbackCalled.set(true));

        assertEquals(HiveMindConfig.ReloadStatus.CREATED_DEFAULTS, result.status());
        assertTrue(result.isSuccess());
        assertTrue(callbackCalled.get());
        assertTrue(Files.isRegularFile(configPath));
        assertFalse(Files.exists(HiveMindConfig.getBackupPath(configPath)));
        assertEquals(100, HiveMindConfig.getAffinityPercent());
        assertTrue(HiveMindConfig.isVisitorTutorialToastsEnabled());
        assertTrue(HiveMindConfig.isSyncHotbarEnabled());
        assertFalse(HiveMindConfig.isSyncMainHandEnabled());
        assertFalse(HiveMindConfig.isMainHandSynced());
        assertFalse(HiveMindConfig.isSyncOffHandEnabled());
        assertFalse(HiveMindConfig.isSharedStorageEnabled());
        assertFalse(HiveMindConfig.areHumorousDeathMessagesEnabled());
    }

    @Test
    void saveCreatesBackupOfPreviousFileAndLeavesNoTempFiles() throws IOException {
        Path configPath = this.tempDir.resolve("hivemind.properties");
        assertTrue(HiveMindConfig.saveToPath(configPath));
        String initialContent = Files.readString(configPath, StandardCharsets.UTF_8);

        Files.writeString(configPath, "affinity=45\nsyncHotbar=false\nvisitorTutorialToasts=false\n", StandardCharsets.UTF_8);
        HiveMindConfig.ReloadResult loaded = HiveMindConfig.loadFromPath(configPath, true, null);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, loaded.status());
        assertEquals(45, HiveMindConfig.getAffinityPercent());
        assertFalse(HiveMindConfig.isSyncHotbarEnabled());
        assertFalse(HiveMindConfig.isVisitorTutorialToastsEnabled());

        assertTrue(HiveMindConfig.saveToPath(configPath));
        Path backupPath = HiveMindConfig.getBackupPath(configPath);
        assertTrue(Files.isRegularFile(backupPath));
        String backupContent = Files.readString(backupPath, StandardCharsets.UTF_8);
        assertTrue(backupContent.contains("affinity=45"));
        assertFalse(initialContent.isEmpty());

        try (var stream = Files.list(this.tempDir)) {
            long lingeringTemp = stream.filter(p -> p.getFileName().toString().endsWith(".tmp")).count();
            assertEquals(0L, lingeringTemp);
        }
    }

    @Test
    void reloadFailureOnUnreadablePathKeepsActiveSettingsWithoutTriggeringTransition() throws IOException {
        Path configPath = this.tempDir.resolve("hivemind.properties");
        Files.writeString(configPath, "affinity=60\nsyncHotbar=false\nsharedKnockback=false\n", StandardCharsets.UTF_8);

        HiveMindConfig.ReloadResult firstLoad = HiveMindConfig.loadFromPath(configPath, false, null);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, firstLoad.status());
        assertEquals(60, HiveMindConfig.getAffinityPercent());
        assertFalse(HiveMindConfig.isSyncHotbarEnabled());
        assertFalse(HiveMindConfig.isSharedKnockbackEnabled());

        // Replace config file with a directory so reading fails with IOException on reload
        Files.delete(configPath);
        Files.createDirectory(configPath);

        AtomicBoolean transitionCalled = new AtomicBoolean(false);
        HiveMindConfig.ReloadResult failedReload = HiveMindConfig.loadFromPath(configPath, true, state -> transitionCalled.set(true));

        assertEquals(HiveMindConfig.ReloadStatus.FAILED_KEPT_PREVIOUS, failedReload.status());
        assertFalse(failedReload.isSuccess());
        assertFalse(transitionCalled.get(), "Slot sync transition must NOT run on failed reload");
        assertEquals(60, HiveMindConfig.getAffinityPercent());
        assertFalse(HiveMindConfig.isSyncHotbarEnabled());
        assertFalse(HiveMindConfig.isSharedKnockbackEnabled());
    }

    @Test
    void reloadFailureOnMalformedUnicodeEscapeKeepsActiveSettings() throws IOException {
        Path configPath = this.tempDir.resolve("hivemind.properties");
        Files.writeString(configPath, "affinity=75\ncomunism=true\n", StandardCharsets.UTF_8);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, HiveMindConfig.loadFromPath(configPath, false, null).status());
        assertEquals(75, HiveMindConfig.getAffinityPercent());
        assertTrue(HiveMindConfig.isComunismEnabled());

        // Malformed unicode escape causes Properties.load to throw IllegalArgumentException
        Files.writeString(configPath, "affinity=10\nbadKey=\\uZZZZ\n", StandardCharsets.UTF_8);

        AtomicBoolean transitionCalled = new AtomicBoolean(false);
        HiveMindConfig.ReloadResult failedReload = HiveMindConfig.loadFromPath(configPath, true, state -> transitionCalled.set(true));

        assertEquals(HiveMindConfig.ReloadStatus.FAILED_KEPT_PREVIOUS, failedReload.status());
        assertFalse(failedReload.isSuccess());
        assertFalse(transitionCalled.get());
        assertEquals(75, HiveMindConfig.getAffinityPercent());
        assertTrue(HiveMindConfig.isComunismEnabled());
    }

    @Test
    void reloadFailureOnSemanticallyInvalidValuesKeepsActiveSettings() throws IOException {
        Path configPath = this.tempDir.resolve("hivemind.properties");
        Files.writeString(
            configPath,
            "affinity=75\nsyncHotbar=false\nsharedKnockback=false\n",
            StandardCharsets.UTF_8
        );
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, HiveMindConfig.loadFromPath(configPath, false, null).status());

        String[] invalidConfigurations = {
            "visitorTutorialToasts=perhaps\n",
            "syncHotbar=perhaps\n",
            "sharedStorage=perhaps\n",
            "syncAdvancements=perhaps\n",
            "sharedMobSoundFilter=unknown\n",
            "sharedMobSoundVolume=101\n",
            "sharedCaveSounds=maybe\n",
            "lavaDamageMode=unknown\n",
            "underwaterBreathMode=unknown\n",
            "dotDamageMode=unknown\n",
            "hungerWeight=NaN\n",
            "xpWeight=999\n"
        };
        for (String invalidConfiguration : invalidConfigurations) {
            Files.writeString(configPath, invalidConfiguration, StandardCharsets.UTF_8);
            AtomicBoolean transitionCalled = new AtomicBoolean(false);

            HiveMindConfig.ReloadResult result = HiveMindConfig.loadFromPath(
                configPath,
                true,
                state -> transitionCalled.set(true)
            );

            assertEquals(HiveMindConfig.ReloadStatus.FAILED_KEPT_PREVIOUS, result.status(), invalidConfiguration);
            assertFalse(result.isSuccess(), invalidConfiguration);
            assertFalse(transitionCalled.get(), invalidConfiguration);
            assertEquals(75, HiveMindConfig.getAffinityPercent(), invalidConfiguration);
            assertFalse(HiveMindConfig.isSyncHotbarEnabled(), invalidConfiguration);
            assertFalse(HiveMindConfig.isSharedKnockbackEnabled(), invalidConfiguration);
        }
    }

    @Test
    void saveFailureIsObservable() throws IOException {
        Path parentAsFile = this.tempDir.resolve("not-a-directory");
        Files.writeString(parentAsFile, "blocking file", StandardCharsets.UTF_8);

        assertFalse(HiveMindConfig.saveToPath(parentAsFile.resolve("config.properties")));
        String errorMessage = HiveMindConfig.getLastSaveErrorMessage();
        assertTrue(errorMessage != null && !errorMessage.isBlank());
    }

    @Test
    void missingConfigThatCannotBeCreatedReportsAppliedButNotPersisted() throws IOException {
        Path parentAsFile = this.tempDir.resolve("not-a-directory");
        Files.writeString(parentAsFile, "blocking file", StandardCharsets.UTF_8);
        AtomicBoolean transitionCalled = new AtomicBoolean(false);

        HiveMindConfig.ReloadResult result = HiveMindConfig.loadFromPath(
            parentAsFile.resolve("config.properties"),
            true,
            state -> transitionCalled.set(true)
        );

        assertEquals(HiveMindConfig.ReloadStatus.FAILED_APPLIED_NOT_PERSISTED, result.status());
        assertFalse(result.isSuccess());
        assertTrue(transitionCalled.get());
        assertEquals(100, HiveMindConfig.getAffinityPercent());
        assertTrue(result.errorMessage() != null && !result.errorMessage().isBlank());
    }

    @Test
    void initialLoadFailureActuallyAppliesDefaults() throws IOException {
        Path configDirAsFile = this.tempDir.resolve("unreadable.properties");
        Files.createDirectory(configDirAsFile);

        HiveMindConfig.ReloadResult result = HiveMindConfig.loadFromPath(configDirAsFile, false, null);

        assertEquals(HiveMindConfig.ReloadStatus.FAILED_USING_DEFAULTS, result.status());
        assertFalse(result.isSuccess());
        assertEquals(100, HiveMindConfig.getAffinityPercent());
        assertTrue(HiveMindConfig.isSyncHotbarEnabled());
        assertTrue(HiveMindConfig.isSharedKnockbackEnabled());
    }

    @Test
    void initialCorruptConfigRecoversAndRestoresLastKnownGoodBackup() throws IOException {
        Path configPath = this.tempDir.resolve("recover.properties");
        Path backupPath = HiveMindConfig.getBackupPath(configPath);
        Files.writeString(configPath, "syncHotbar=not-a-boolean\n", StandardCharsets.UTF_8);
        Files.writeString(backupPath, "affinity=42\nhumorousDeathMessages=true\n", StandardCharsets.UTF_8);

        HiveMindConfig.ReloadResult result = HiveMindConfig.loadFromPath(configPath, false, null);

        assertEquals(HiveMindConfig.ReloadStatus.LOADED_FROM_BACKUP, result.status());
        assertTrue(result.isSuccess());
        assertEquals(42, HiveMindConfig.getAffinityPercent());
        assertTrue(HiveMindConfig.areHumorousDeathMessagesEnabled());
        assertTrue(Files.readString(configPath, StandardCharsets.UTF_8).contains("affinity=42"));
        assertTrue(Files.readString(backupPath, StandardCharsets.UTF_8).contains("affinity=42"));
    }

    @Test
    void isolatedStoresDoNotShareMutableStateAndReuseImmutableSnapshots() {
        HiveMindConfigStore storeA = new HiveMindConfigStore(this.tempDir.resolve("store-a.properties"));
        HiveMindConfigStore storeB = new HiveMindConfigStore(this.tempDir.resolve("store-b.properties"));

        assertTrue(storeA.setAffinityPercent(35));
        assertTrue(storeA.setBooleanSetting(HiveMindConfig.KEY_SHARED_KNOCKBACK, false));
        assertTrue(storeB.setAffinityPercent(80));

        assertEquals(35, storeA.toHiveSettings().affinity());
        assertFalse(storeA.toHiveSettings().sharedKnockback());
        assertEquals(80, storeB.toHiveSettings().affinity());
        assertTrue(storeB.toHiveSettings().sharedKnockback());
        assertEquals(100, HiveMindConfig.getAffinityPercent());

        HiveSettings snap1 = storeA.toHiveSettings();
        HiveSettings snap2 = storeA.toHiveSettings();
        assertSame(snap1, snap2, "Unchanged store must return the cached immutable HiveSettings without allocation");

        HiveMindConfig.SlotSyncState slotSnap1 = storeA.getSlotSyncState();
        HiveMindConfig.SlotSyncState slotSnap2 = storeA.getSlotSyncState();
        assertSame(slotSnap1, slotSnap2, "Unchanged store must return cached SlotSyncState without allocation");

        assertTrue(storeA.setBooleanSettingWithTransition(HiveMindConfig.KEY_SYNC_HOTBAR, false, nextSlots ->
            assertFalse(nextSlots.syncHotbar())
        ));
        assertNotEquals(snap1, storeA.toHiveSettings());
    }

    @Test
    void worldHiveConfigAndInvitePermissionPersistAndFilterRoster() {
        Path configPath = this.tempDir.resolve("world-hive.properties");
        HiveMindConfigStore writer = new HiveMindConfigStore(configPath);
        assertEquals(HiveMindConfig.DEFAULT_WORLD_HIVE_NAME, writer.getDefaultHiveName());
        assertEquals(DefaultHiveJoinMode.EVERYONE, writer.getDefaultHiveJoinMode());
        assertTrue(writer.isAllowNoHiveEnabled());
        assertTrue(writer.isShowKofiButtonEnabled());
        assertEquals(HiveInvitePermission.LEADER_ONLY, writer.toHiveSettings().invitePermission());

        assertTrue(writer.applyWorldHiveConfig(false, "Lobby", DefaultHiveJoinMode.SELECTED, "Alice, Bob", false, false));
        assertTrue(writer.setInvitePermission(HiveInvitePermission.LEADER_ONLY));

        HiveMindConfigStore reader = new HiveMindConfigStore(configPath);
        HiveMindConfig.ReloadResult reloaded = reader.loadFromPath(configPath, false, null);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, reloaded.status());
        assertEquals("Lobby", reader.getDefaultHiveName());
        assertEquals(DefaultHiveJoinMode.SELECTED, reader.getDefaultHiveJoinMode());
        assertEquals("Alice, Bob", reader.getDefaultHiveMembers());
        assertFalse(reader.isAllowNoHiveEnabled());
        assertFalse(reader.isShowKofiButtonEnabled());
        assertEquals(HiveInvitePermission.LEADER_ONLY, reader.toHiveSettings().invitePermission());
        assertTrue(reader.isPlayerInDefaultHiveRoster(java.util.UUID.randomUUID(), "alice"));
        assertFalse(reader.isPlayerInDefaultHiveRoster(java.util.UUID.randomUUID(), "Charlie"));
    }

    @Test
    void humorousDeathMessagesAreFileOnlyOffByDefaultAndPersisted() throws IOException {
        Path configPath = this.tempDir.resolve("death-messages.properties");
        Files.writeString(configPath, "humorousDeathMessages=true\n", StandardCharsets.UTF_8);

        HiveMindConfig.ReloadResult loaded = HiveMindConfig.loadFromPath(configPath, false, null);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, loaded.status());
        assertTrue(HiveMindConfig.areHumorousDeathMessagesEnabled());

        assertTrue(HiveMindConfig.saveToPath(configPath));
        String saved = Files.readString(configPath, StandardCharsets.ISO_8859_1);
        assertTrue(saved.contains("humorousDeathMessages=true"));
    }

    @org.junit.jupiter.api.Test
    void syncedInventorySlotsMaskPersistsAndFallsBackToSyncHotbar() throws java.io.IOException {
        java.nio.file.Path configPath = tempDir.resolve("slot-mask.properties");
        HiveMindConfigStore store = new HiveMindConfigStore(configPath);
        long customMask = HiveSettings.parseSlotMask("0-2,9-11,35");
        store.setSyncedInventorySlotsMask(customMask);

        HiveMindConfigStore reloaded = new HiveMindConfigStore(configPath);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, reloaded.loadFromPath(configPath, false, null).status());
        HiveSettings reloadedSettings = reloaded.toHiveSettings();
        assertEquals(customMask, reloadedSettings.syncedInventorySlotsMask());
        assertTrue(reloadedSettings.isInventorySlotSynced(0));
        assertFalse(reloadedSettings.isInventorySlotSynced(3));
        assertTrue(reloadedSettings.isInventorySlotSynced(9));
        assertTrue(reloadedSettings.isInventorySlotSynced(35));

        // Legacy properties without syncedInventorySlots should derive mask from syncHotbar=false -> 9-35
        java.nio.file.Path legacyPath = tempDir.resolve("legacy-slots.properties");
        java.nio.file.Files.writeString(legacyPath, "syncHotbar=false\n");
        HiveMindConfigStore legacyReader = new HiveMindConfigStore(legacyPath);
        assertEquals(HiveMindConfig.ReloadStatus.LOADED, legacyReader.loadFromPath(legacyPath, false, null).status());
        assertEquals(HiveMindConfig.MAIN_INVENTORY_SLOT_MASK, legacyReader.toHiveSettings().syncedInventorySlotsMask());
    }
}
