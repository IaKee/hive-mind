package net.iakee.hivemind.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HivePhoneticNamesTest {
    @Test
    void startsWithAlphaHiveAndSkipsTakenNamesAndCombinations() {
        assertEquals("Alpha Hive", HivePhoneticNames.nextAvailableName(Set.of()));
        assertEquals("Bravo Hive", HivePhoneticNames.nextAvailableName(Set.of("alpha hive", "alpha_hive")));

        Set<String> taken = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            String next = HivePhoneticNames.nextAvailableName(taken);
            assertFalse(next.isBlank());
            assertTrue(next.endsWith(" Hive"));
            assertTrue(taken.add(next.toLowerCase()));
            taken.add(next.toLowerCase().replace(' ', '_'));
        }
        assertTrue(taken.contains("zulu hive"));
        assertTrue(taken.stream().anyMatch(name -> name.contains("omega") || name.split(" ").length >= 3));
    }
}
