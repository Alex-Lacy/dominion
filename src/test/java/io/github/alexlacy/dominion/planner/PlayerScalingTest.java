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
        // Twice the veins for four times the players (the square root) for the rarer ores, so they keep their
        // spacing; coal and iron keep step with players up to 8 first, so about 2.8 times.
        assertTrue(sixteen >= 2 * four + 4 && sixteen <= 2 * four + 10, four + " veins for 4 players, " + sixteen + " for 16");
    }

    @Test
    void coalAndIronKeepStepWithPlayersUpToEight() {
        for (int n : new int[] {2, 4, 6, 8}) {
            assertTrue(count(n, "coal") >= n * 3 / 2, n + " players, coal veins " + count(n, "coal"));
            assertTrue(count(n, "iron") >= n, n + " players, iron veins " + count(n, "iron"));
        }
        // Past 8 they still grow, and every other ore still has fewer veins than players.
        assertTrue(count(16, "iron") > count(8, "iron") && count(16, "coal") > count(8, "coal"));
        for (String rare : new String[] {"gold", "redstone", "lapis", "diamond"}) assertTrue(count(16, rare) < 8, rare);
    }

    private static int count(int players, String ore) {
        return players(players).veins().stream().filter(v -> v.name().equals(ore)).findFirst().orElseThrow().count();
    }

    @Test
    void biggerGroupsGetBiggerVeinsNotOnlyMore() {
        for (int i = 0; i < DefaultPreset.VEINS.size(); i++) {
            VeinSpec four = players(4).veins().get(i), sixteen = players(16).veins().get(i);
            assertTrue(sixteen.radius() > four.radius(), four.name());
            // The ore per player is the same either way.
            assertEquals(four.oreBlocks() * (double) four.count() / 4, sixteen.oreBlocks() * (double) sixteen.count() / 16,
                    0.05 * four.oreBlocks() * four.count() / 4, four.name());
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
