package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PresetTextTest {
    @Test
    void defaultPresetRoundTrips() {
        assertEquals(DefaultPreset.REGIONS, PresetText.parseRegions(PresetText.formatRegions(DefaultPreset.REGIONS)));
        assertEquals(DefaultPreset.VEINS, PresetText.parseVeinTypes(PresetText.formatVeinTypes(DefaultPreset.VEINS)));
        var sized = PlannerConfig.defaults().veins();
        assertEquals(sized, PresetText.parseVeins(PresetText.formatVeins(sized)));
    }

    @Test
    void shortBiomeNamesGetTheMinecraftNamespace() {
        assertEquals(new RegionSpec("minecraft:plains", Band.TEMPERATE, RegionSpec.Kind.LAND, Terrain.FLAT), PresetText.parseRegion("plains temperate"));
        assertEquals("minecraft:swamp", PresetText.parseVein("coal 2 40 900 swamp").homes().get(0));
    }

    @Test
    void badLinesSayWhatIsWrong() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> PresetText.parseVein("coal 2"));
        assertTrue(e.getMessage().contains("<ore>"));
        assertThrows(IllegalArgumentException.class, () -> PresetText.parseRegion("minecraft:plains TROPICAL"));
    }

    @Test
    void testPresetPassesEveryCheckOnFiftySeeds() {
        for (long seed = 1; seed <= 50; seed++) {
            ContinentPlan plan = ContinentPlan.create(seed, PlannerConfig.test());
            assertTrue(plan.problems().isEmpty(), "seed " + seed + ": " + plan.problems());
            assertTrue(plan.borderSide() < 2000, "test world should be small, was " + plan.borderSide());
        }
    }
}
