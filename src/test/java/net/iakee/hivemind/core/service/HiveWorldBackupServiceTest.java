package net.iakee.hivemind.core.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveWorldBackupServiceTest {
    @TempDir
    Path tempDir;

    @Test
    void createsTimestampedZipContainingWorldFiles() throws IOException {
        Path world = this.tempDir.resolve("world");
        Files.createDirectories(world.resolve("data/hivemind"));
        Files.writeString(world.resolve("level.dat"), "level", StandardCharsets.UTF_8);
        Files.writeString(world.resolve("data/hivemind/state.dat"), "state", StandardCharsets.UTF_8);
        Files.writeString(world.resolve("session.lock"), "locked", StandardCharsets.UTF_8);

        HiveWorldBackupService.BackupResult result = HiveWorldBackupService.createBackup(
            world,
            this.tempDir.resolve("backups"),
            Instant.parse("2026-11-30T23:45:00Z")
        );

        assertTrue(result.success(), result.errorMessage());
        assertEquals("hivemind-cleanup-20261130-234500.zip", result.path().getFileName().toString());
        try (ZipFile zip = new ZipFile(result.path().toFile())) {
            assertNotNull(zip.getEntry("level.dat"));
            assertNotNull(zip.getEntry("data/hivemind/state.dat"));
            org.junit.jupiter.api.Assertions.assertNull(zip.getEntry("session.lock"));
        }
    }
}
