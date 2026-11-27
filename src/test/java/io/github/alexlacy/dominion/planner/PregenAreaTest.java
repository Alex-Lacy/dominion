package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PregenAreaTest {
    @Test
    void coversAllLandWithAMarginAndStartsAtTheCentre() {
        ContinentPlan plan = ContinentPlan.create(20261127L, PlannerConfig.defaults());
        int[] chunks = PregenArea.chunks(plan, 6);
        int n = PregenArea.count(chunks);
        double r = plan.continentRadius();
        // Roughly the continent's area in chunks, plus the coastal margin: more than the land, far less than a square.
        double landChunks = Math.PI * r * r / 256;
        assertTrue(n > landChunks, "only " + n + " chunks for about " + Math.round(landChunks) + " of land");
        assertTrue(n < 4 * landChunks, n + " chunks is far more than the land needs (" + Math.round(landChunks) + ")");
        assertArrayEquals(new int[] {0, 0}, PregenArea.first(chunks));
        // Every land sample on a coarse grid is in the list.
        int lim = (int) (r * 1.4);
        for (int x = -lim; x <= lim; x += 64) {
            for (int z = -lim; z <= lim; z += 64) {
                if (plan.landness(x, z) > 0) {
                    assertTrue(PregenArea.contains(chunks, Math.floorDiv(x, 16), Math.floorDiv(z, 16)), "land at " + x + ", " + z + " left out");
                }
            }
        }
        System.out.printf("pregen: %d chunks for a continent %.0f blocks across%n", n, 2 * r);
    }
}
