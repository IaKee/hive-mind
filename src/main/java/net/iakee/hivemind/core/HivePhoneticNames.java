package net.iakee.hivemind.core;

import java.util.Locale;
import java.util.Set;

/**
 * Generates readable NATO/phonetic alphabet names (and combinations once singles are taken)
 * for unnamed or default custom Hives.
 */
public final class HivePhoneticNames {
    private static final String[] PHONETIC_WORDS = {
        "Alpha",
        "Bravo",
        "Charlie",
        "Delta",
        "Echo",
        "Foxtrot",
        "Golf",
        "Hotel",
        "India",
        "Juliett",
        "Kilo",
        "Lima",
        "Mike",
        "November",
        "Oscar",
        "Papa",
        "Quebec",
        "Romeo",
        "Sierra",
        "Tango",
        "Uniform",
        "Victor",
        "Whiskey",
        "Xray",
        "Yankee",
        "Zulu"
    };

    private static final String[] EXTRA_SUFFIXES = {
        "Omega",
        "Prime",
        "Nova",
        "Apex"
    };

    private HivePhoneticNames() {
    }

    /**
     * Picks the first available phonetic Hive name (e.g. {@code "Alpha Hive"}, {@code "Bravo Hive"},
     * then combinations such as {@code "Alpha Omega Hive"} or {@code "Alpha Bravo Hive"}) not present
     * in {@code takenLowerNames}.
     */
    public static String nextAvailableName(Set<String> takenLowerNames) {
        for (String word : PHONETIC_WORDS) {
            String candidate = word + " Hive";
            if (!isTaken(candidate, takenLowerNames)) {
                return candidate;
            }
        }
        for (String first : PHONETIC_WORDS) {
            for (String second : EXTRA_SUFFIXES) {
                String candidate = first + " " + second + " Hive";
                if (!isTaken(candidate, takenLowerNames)) {
                    return candidate;
                }
            }
            for (String second : PHONETIC_WORDS) {
                if (first.equals(second)) {
                    continue;
                }
                String candidate = first + " " + second + " Hive";
                if (!isTaken(candidate, takenLowerNames)) {
                    return candidate;
                }
            }
        }
        int n = 1;
        while (true) {
            String candidate = "Alpha Hive " + n;
            if (!isTaken(candidate, takenLowerNames)) {
                return candidate;
            }
            n++;
        }
    }

    private static boolean isTaken(String displayCandidate, Set<String> takenLowerNames) {
        String lowerDisplay = displayCandidate.toLowerCase(Locale.ROOT);
        String lowerTeam = displayCandidate.replace(' ', '_').toLowerCase(Locale.ROOT);
        return takenLowerNames.contains(lowerDisplay) || takenLowerNames.contains(lowerTeam);
    }
}
