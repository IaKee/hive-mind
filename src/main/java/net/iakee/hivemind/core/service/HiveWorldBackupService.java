package net.iakee.hivemind.core.service;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Creates an explicit, recoverable world snapshot before destructive Hive cleanup. */
public final class HiveWorldBackupService {
    private static final DateTimeFormatter FILE_TIMESTAMP =
        DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private HiveWorldBackupService() {
    }

    public static BackupResult backupBeforeCleanup(MinecraftServer server) {
        server.saveEverything(false, true, true);
        Path worldRoot = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        Path parent = worldRoot.getParent();
        Path backupsDir = (parent != null ? parent : worldRoot).resolve("backups");
        return createBackup(worldRoot, backupsDir, Instant.now());
    }

    public static BackupResult createBackup(Path worldRoot, Path backupsDir, Instant timestamp) {
        Path normalizedWorld = worldRoot.toAbsolutePath().normalize();
        Path normalizedBackups = backupsDir.toAbsolutePath().normalize();
        Path output = normalizedBackups.resolve(
            "hivemind-cleanup-" + FILE_TIMESTAMP.format(timestamp != null ? timestamp : Instant.now()) + ".zip"
        );
        try {
            if (!Files.isDirectory(normalizedWorld)) {
                return new BackupResult(false, output, "World directory does not exist: " + normalizedWorld);
            }
            Files.createDirectories(normalizedBackups);
            try (
                OutputStream fileOut = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                ZipOutputStream zip = new ZipOutputStream(fileOut);
                var paths = Files.walk(normalizedWorld).sorted(Comparator.naturalOrder())
            ) {
                for (Path path : paths.toList()) {
                    if (!Files.isRegularFile(path) || path.getFileName().toString().equals("session.lock")) {
                        continue;
                    }
                    String entryName = normalizedWorld.relativize(path).toString().replace('\\', '/');
                    ZipEntry entry = new ZipEntry(entryName);
                    entry.setTime(Files.getLastModifiedTime(path).toMillis());
                    zip.putNextEntry(entry);
                    try (InputStream in = Files.newInputStream(path)) {
                        in.transferTo(zip);
                    }
                    zip.closeEntry();
                }
            }
            return new BackupResult(true, output, null);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(output);
            } catch (IOException ignored) {
            }
            return new BackupResult(false, output, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    public record BackupResult(boolean success, Path path, String errorMessage) {
    }
}
