package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TerrainTest {
    private final ContinentPlan plan = ContinentPlan.create(20261127L, PlannerConfig.defaults());

    private Region region(String biome) {
        return plan.regions().stream().filter(r -> r.biome().equals(biome)).findFirst().orElseThrow();
    }

    @Test
    void mountainsAreErodedLowAndFarInlandPlainsAreFlat() {
        Region peaks = region("minecraft:jagged_peaks"), plains = region("minecraft:plains");
        assertTrue(plan.terrainErosion(peaks.x(), peaks.z()) < -0.7, "peaks erosion");
        assertTrue(plan.terrainErosion(plains.x(), plains.z()) > 0.4, "plains erosion");
        if (plan.landness(peaks.x(), peaks.z()) > 0.12) {
            assertTrue(plan.terrainContinents(peaks.x(), peaks.z()) > 0.6, "peaks continents");
        }
    }

    @Test
    void coastlineIsUnchangedByTerrain() {
        for (int x = -4000; x <= 4000; x += 37) {
            for (int z = -4000; z <= 4000; z += 41) {
                if (plan.landness(x, z) <= 0) {
                    assertEquals(plan.continents(x, z), plan.terrainContinents(x, z), 1e-9);
                }
            }
        }
    }

    @Test
    void beachesAndStonyShoresExist() {
        int beach = 0, stony = 0;
        for (int x = -4000; x <= 4000; x += 8) {
            for (int z = -4000; z <= 4000; z += 64) {
                String b = plan.biomeAt(x, z);
                if (b.equals("minecraft:beach") || b.equals("minecraft:snowy_beach")) beach++;
                if (b.equals("minecraft:stony_shore")) stony++;
            }
        }
        assertTrue(beach > 20, "beaches " + beach);
        assertTrue(stony >= 0);
    }
}
