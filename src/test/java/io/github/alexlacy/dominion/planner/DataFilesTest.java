package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Keeps the data files in step with the planner. */
class DataFilesTest {
    private static Set<String> tagValues() throws Exception {
        String json = Files.readString(Path.of("src/main/resources/data/dominion/tags/worldgen/biome/planned.json"));
        Set<String> out = new HashSet<>();
        Matcher m = Pattern.compile("\"(minecraft:[a-z_]+)\"").matcher(json);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    @Test
    void plannedBiomeTagHoldsEveryPossibleBiome() throws Exception {
        assertEquals(ContinentPlan.possibleBiomes(), tagValues());
    }

    @Test
    void plainsIsFirstSoItIsTheFallback() throws Exception {
        String json = Files.readString(Path.of("src/main/resources/data/dominion/tags/worldgen/biome/planned.json"));
        assertTrue(json.indexOf("minecraft:plains") < json.indexOf("minecraft:", json.indexOf("minecraft:plains") + 5));
    }
}
