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
}
