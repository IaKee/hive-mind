package net.iakee.hivemind.core;

import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HivePasswordSecurityTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void pbkdf2UsesRandomSaltsAndVerifiesPasswords() {
        String hashA = HiveMind.hashPassword("hunter2");
        String hashB = HiveMind.hashPassword("hunter2");

        assertTrue(hashA.startsWith("pbkdf2_sha256$"));
        assertTrue(hashB.startsWith("pbkdf2_sha256$"));
        assertNotEquals(hashA, hashB, "Random salt must produce distinct hashes for the same password");

        HiveMind hive = new HiveMind("team:Secure");
        hive.setPrivacyMode(HivePrivacyMode.PASSWORD);
        hive.setPassword("hunter2");

        assertTrue(hive.hasPassword());
        assertFalse(hive.isLegacyPasswordHash());
        assertTrue(hive.matchesPassword("hunter2"));
        assertFalse(hive.matchesPassword("wrong"));
        assertFalse(hive.matchesPassword(null));
    }

    @Test
    void legacySha256HashVerifiesAndMigratesToPbkdf2OnFirstMatch() {
        String hiveId = "team:LegacyHive";
        String legacyHash = HiveMind.legacySha256Hash(hiveId, "old-secret");

        HiveMind hive = new HiveMind(hiveId);
        hive.applyManagementFromCodec(
            UUID.randomUUID(),
            "Leader",
            HivePrivacyMode.PASSWORD,
            legacyHash,
            Map.of(),
            true,
            HiveSettings.defaults(),
            Optional.of(true)
        );

        assertTrue(hive.hasPassword());
        assertTrue(hive.isLegacyPasswordHash());
        assertEquals(legacyHash, hive.passwordHashForCodec());

        assertFalse(hive.matchesPassword("wrong-secret"));
        assertTrue(hive.isLegacyPasswordHash(), "Failed match must not alter stored hash");

        assertTrue(hive.matchesPassword("old-secret"));
        assertFalse(hive.isLegacyPasswordHash(), "Successful match must migrate legacy hash to PBKDF2");
        assertTrue(hive.passwordHashForCodec().startsWith("pbkdf2_sha256$"));
        assertTrue(hive.matchesPassword("old-secret"), "Migrated PBKDF2 hash must continue to verify");
        assertFalse(hive.matchesPassword("wrong-secret"));
    }
}
