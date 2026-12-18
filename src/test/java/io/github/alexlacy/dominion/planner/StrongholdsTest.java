package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.CellPos;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The End stays reachable: strongholds sit under the continent, away from founding spots; their land is ordinary claimable land. */
class StrongholdsTest {
    @Test
    void everyWorldGetsStrongholdsOnClaimableLand() {
        int total = 0, veinFree = 0;
        for (int players : new int[] {1, 2, 4, 8, 16}) {
            for (double size : new double[] {0.5, 1, 2}) {
                for (long seed : new long[] {7, 42, 1234}) {
                    ContinentPlan plan = ContinentPlan.create(seed, ClaimSurveyTest.world(players, size));
                    ClaimSurvey survey = ClaimSurvey.create(plan, players);
                    List<Strongholds.Site> sites = survey.strongholds();
                    String w = players + " players, size " + size + ", seed " + seed;
                    assertEquals(Strongholds.count(players), sites.size(), w);
                    for (var s : sites) {
                        assertFalse(plan.biomeAt(s.x(), s.z()).contains("ocean"), w + ": stronghold under the sea at " + s);
                        double nearest = plan.regions().stream().mapToDouble(g -> s.distance(g.x(), g.z())).min().orElse(0);
                        assertTrue(nearest >= Math.min(Strongholds.GROUND_RADIUS, 0.5 * plan.config().regionSizeBlocks()), w + ": stronghold " + s + " only " + nearest + " from a region centre");
                        var grid = survey.layout().grid();
                        CellPos c = grid.cellOfBlock(s.x(), s.z());
                        assertTrue(survey.cell(c).claimable(), w + ": the cell over a stronghold cannot be claimed");
                        total++;
                        int d = Strongholds.VEIN_CLEAR;
                        if (plan.veinsWithin(s.x() - d, s.z() - d, s.x() + d, s.z() + d).isEmpty()) veinFree++;
                    }
                    if (seed == 7) System.out.printf("%s: strongholds %s, continent radius %.0f%n", w, sites, plan.continentRadius());
                }
            }
        }
        // Sites skip ground an ore vein reaches whenever there's anywhere else solid to go.
        System.out.printf("strongholds clear of ore veins: %d of %d%n", veinFree, total);
        assertTrue(veinFree * 4 >= total * 3, "only " + veinFree + " of " + total + " strongholds are clear of ore veins");
    }

    @Test
    void oneStrongholdPerEightPlayers() {
        assertEquals(1, Strongholds.count(1));
        assertEquals(1, Strongholds.count(8));
        assertEquals(2, Strongholds.count(9));
        assertEquals(2, Strongholds.count(16));
    }
}
