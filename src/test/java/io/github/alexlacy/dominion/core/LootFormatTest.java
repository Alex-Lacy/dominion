package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Loot tables are in the 26.3 format: one "condition" object with a "type" (several are wrapped in minecraft:all_of)
 * and "modifier" lists of typed functions. The old "conditions"/"functions" lists are ignored by 26.3 without an error,
 * so a table in that format loads but drops its conditions and counts. LootGameTests checks the effect in game.
 */
class LootFormatTest {
    private static final Pattern OLD = Pattern.compile("\"(conditions|functions)\"\\s*:|\"(condition|function)\"\\s*:\\s*\"");

    @Test
    void noOldFormatLoot() throws Exception {
        List<Path> files;
        try (Stream<Path> s = Files.walk(Path.of("src/main/resources/data/dominion/loot_table"))) {
            files = s.filter(p -> p.toString().endsWith(".json")).toList();
        }
        assertFalse(files.isEmpty());
        for (Path f : files) {
            var m = OLD.matcher(Files.readString(f));
            if (m.find()) org.junit.jupiter.api.Assertions.fail(f + " uses the pre-26.3 loot format: " + m.group());
        }
    }
}
