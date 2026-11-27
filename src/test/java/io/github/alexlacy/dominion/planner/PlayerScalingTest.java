package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlayerScalingTest {
    private static PlannerConfig players(int n) {
        return PlannerConfig.forPlayers(n, 1.0, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    @Test
    void anyGroupSizeGetsAValidWorld() {
        for (int n : new int[] {1, 2, 4, 8, 16, 32, 64}) {
            for (long seed = 1; seed <= 12; seed++) {
                ContinentPlan plan = ContinentPlan.create(seed, players(n));
                assertTrue(plan.problems().isEmpty(), n + " players, seed " + seed + ": " + plan.problems());
            }
        }
    }

    @Test
    void landPerPlayerStaysAboutTheSame() {
        double four = landArea(players(4)) / 4, sixteen = landArea(players(16)) / 16, one = landArea(players(1));
        assertEquals(1.0, sixteen / four, 0.1);
        assertTrue(one / four > 0.5 && one / four < 1.6, "1 player gets " + one / four + " of the 4-player share");
    }

    @Test
    void veinCountGrowsWithPlayers() {
        int four = total(ContinentPlan.create(5, players(4))), sixteen = total(ContinentPlan.create(5, players(16)));
        assertTrue(sixteen >= 3 * four, four + " veins for 4 players, " + sixteen + " for 16");
    }

    @Test
    void veinSizeDoesNotGrowWithGroupSize() {
        for (int i = 0; i < DefaultPreset.VEINS.size(); i++) {
            assertEquals(players(4).veins().get(i).radius(), players(32).veins().get(i).radius());
        }
    }

    @Test
    void fourPlayerWorldIsAboutTheSizeAlTried() {
        ContinentPlan plan = ContinentPlan.create(20261127L, players(4));
        assertEquals(1318, 2 * plan.continentRadius(), 60);
    }

    private static double landArea(PlannerConfig c) {
        double r = c.regionSizeBlocks();
        return c.regions().stream().filter(x -> x.kind() == RegionSpec.Kind.LAND).count() * r * r;
    }

    private static int total(ContinentPlan plan) {
        return plan.veinChunks().values().stream().mapToInt(java.util.Set::size).sum();
    }
}
