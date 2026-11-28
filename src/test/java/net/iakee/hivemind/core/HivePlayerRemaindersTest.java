package net.iakee.hivemind.core;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HivePlayerRemaindersTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void sanitizesNegativeAndNonFiniteRemaindersAndPrunesEmptyEntries() {
        HivePlayerRemainders remainders = new HivePlayerRemainders();
        UUID playerId = UUID.randomUUID();

        remainders.setDamage(playerId, Double.NaN);
        remainders.setHeal(playerId, -1.5D);
        remainders.setAbsorption(playerId, Double.POSITIVE_INFINITY);
        remainders.setHealthBoost(playerId, 0.0D);
        remainders.setInfestedChanceScale(playerId, 1.0D);
        assertEquals(0.0D, remainders.getDamage(playerId));
        assertEquals(0.0D, remainders.getHeal(playerId));
        assertEquals(1.0D, remainders.getInfestedChanceScale(playerId));
        assertTrue(remainders.exportSnapshots().isEmpty());

        remainders.setDamage(playerId, 0.45D);
        remainders.setInfestedChanceScale(playerId, 0.5D);
        remainders.setEffectDuration(playerId, MobEffects.POISON, 0.75D);
        remainders.setEffectTrigger(playerId, MobEffects.POISON, 0.25D);
        assertEquals(1, remainders.exportSnapshots().size());

        remainders.clearVital(playerId);
        assertEquals(0.0D, remainders.getDamage(playerId));
        assertEquals(1.0D, remainders.getInfestedChanceScale(playerId));
        assertEquals(0.75D, remainders.getEffectDuration(playerId, MobEffects.POISON));

        remainders.clearAllEffects();
        assertTrue(remainders.exportSnapshots().isEmpty());
    }

    @Test
    void snapshotExportAndImportPreservesValidValues() {
        HivePlayerRemainders source = new HivePlayerRemainders();
        UUID playerId = UUID.randomUUID();
        source.setDamage(playerId, 0.3D);
        source.setHeal(playerId, 0.2D);
        source.setAbsorption(playerId, 0.1D);
        source.setHealthBoost(playerId, 0.6D);
        source.setInfestedChanceScale(playerId, 0.4D);
        source.setEffectDuration(playerId, MobEffects.SPEED, 0.8D);
        source.setEffectTrigger(playerId, MobEffects.BAD_OMEN, 0.5D);

        Map<UUID, HivePlayerRemainders.Snapshot> exported = source.exportSnapshots();
        HivePlayerRemainders restored = new HivePlayerRemainders();
        exported.forEach(restored::importSnapshot);

        assertEquals(0.3D, restored.getDamage(playerId));
        assertEquals(0.2D, restored.getHeal(playerId));
        assertEquals(0.1D, restored.getAbsorption(playerId));
        assertEquals(0.6D, restored.getHealthBoost(playerId));
        assertEquals(0.4D, restored.getInfestedChanceScale(playerId));
        assertEquals(0.8D, restored.getEffectDuration(playerId, MobEffects.SPEED));
        assertEquals(0.5D, restored.getEffectTrigger(playerId, MobEffects.BAD_OMEN));
    }
}
