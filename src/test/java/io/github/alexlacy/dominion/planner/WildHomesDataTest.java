package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.Scarcity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The spawn modifiers tools/gen-wild-homes.py writes match the scarcity data: a homed animal spawns in none of the
 * listed biomes that aren't its homes, and in all of its homes the design added spawns to. Re-run the tool after
 * changing an animal's homes.
 */
class WildHomesDataTest {
    static final Path DIR = Path.of("src/main/resources/data/dominion/neoforge/biome_modifier");

    @Test
    void animalsSpawnOnlyAtHome() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        Scarcity s = ScarcityTest.scarcity();
        Map<String, List<String>> animals = new java.util.LinkedHashMap<>(s.animals());
        animals.putAll(s.breeders());
        for (var a : animals.entrySet()) {
            String file = "spawns_remove_" + a.getKey().substring(a.getKey().indexOf(':') + 1) + ".json";
            Path p = DIR.resolve(file);
            boolean anyAway = e.biomes().values().stream().anyMatch(b -> !Scarcity.isHome(a.getValue(), b.id(), b.band()));
            if (!anyAway) continue;
            assertTrue(Files.exists(p), file + " is missing: run tools/gen-wild-homes.py");
            String text = Files.readString(p);
            assertTrue(text.contains("dominion:in_dominion_worlds") && text.contains("\"" + a.getKey() + "\""), file);
            for (Economy.Biome b : e.biomes().values()) {
                boolean home = Scarcity.isHome(a.getValue(), b.id(), b.band());
                assertTrue(home != text.contains("\"" + b.id() + "\""), a.getKey() + " in " + b.id() + ": home " + home + ", but " + file + " disagrees");
            }
        }
    }

    @Test
    void addedSpawnsAreAtHome() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        Scarcity s = ScarcityTest.scarcity();
        String[][] adds = {{"sheep", "stony_peaks"}, {"goat", "stony_peaks"}, {"pig", "mangrove_swamp"}, {"sheep", "pale_garden"},
                {"cow", "meadow"}, {"rabbit", "savanna"}, {"rabbit", "badlands"}};
        for (String[] a : adds) {
            Path p = DIR.resolve("spawns_add_" + a[0] + "_" + a[1] + ".json");
            assertTrue(Files.exists(p), p + " is missing");
            String animal = "minecraft:" + a[0], biome = "minecraft:" + a[1];
            assertTrue(Scarcity.isHome(s.breedHomes(animal), biome, e.biome(biome).band()), animal + " is added to " + biome + " but not homed there");
        }
        // Rabbits left the high peaks (goats live there); goats live on the slopes and peaks.
        for (String peak : new String[] {"minecraft:frozen_peaks", "minecraft:jagged_peaks"}) {
            assertFalse(Scarcity.isHome(s.breedHomes("minecraft:rabbit"), peak, "frozen"));
            assertTrue(Scarcity.isHome(s.breedHomes("minecraft:goat"), peak, "frozen"));
        }
        assertTrue(Files.readString(DIR.resolve("wild_patches.json")).contains("dominion:wild_cocoa"));
    }
}
