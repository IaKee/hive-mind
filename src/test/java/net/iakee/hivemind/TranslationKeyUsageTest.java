package net.iakee.hivemind;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every literal translation key used in the main sources must exist in the reference language files.
 * {@code scripts/validate-translations.mjs} only compares language files with each other, so a key that is
 * misspelled in code (e.g. {@code hivemind.hive.privacy.open} vs {@code hivemind.privacy.open}) slips through
 * and renders as a raw key in the UI.
 */
class TranslationKeyUsageTest {
    private static final Path SOURCES = Path.of("src", "main", "java");
    private static final Path LANG_DIR = Path.of("src", "main", "resources", "assets", "hivemind", "lang");
    private static final Pattern KEY_LITERAL = Pattern.compile("\"((?:key\\.)?hivemind\\.[a-z0-9_.]+)\"");

    @Test
    void everyLiteralKeyInSourcesExistsInSupportedLanguages() throws IOException {
        TreeSet<String> usedKeys = collectUsedKeys();
        assertFalse(usedKeys.isEmpty(), "no translation key literals found; is the working directory the project root?");

        for (String lang : List.of("en_us", "pt_br")) {
            JsonObject json = JsonParser.parseString(
                Files.readString(LANG_DIR.resolve(lang + ".json"), StandardCharsets.UTF_8)
            ).getAsJsonObject();
            List<String> missing = new ArrayList<>();
            for (String key : usedKeys) {
                if (!json.has(key)) {
                    missing.add(key);
                }
            }
            assertTrue(missing.isEmpty(), lang + ".json is missing keys used in code: " + missing);
        }
    }

    private static TreeSet<String> collectUsedKeys() throws IOException {
        TreeSet<String> keys = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher matcher = KEY_LITERAL.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    String key = matcher.group(1);
                    // Prefixes such as "death.hivemind.starve." are concatenated at runtime.
                    if (!key.endsWith(".")) {
                        keys.add(key);
                    }
                }
            }
        }
        return keys;
    }
}
