package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** No 3 x 3 start can hold two vein centres: every pair of veins sits three claim cells apart or more. */
class VeinSpacingTest {
    @Test
    void everyVeinIsThreeCellsFromEveryOther() {
        for (int players : new int[] {1, 4, 16}) {
            for (long seed = 0; seed < 3; seed++) {
                PlannerConfig c = PlannerConfig.forPlayers(players, 1.0, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS);
                ContinentPlan plan = ContinentPlan.create(seed, c);
                ClaimSurvey survey = ClaimSurvey.create(plan, players);
                int cb = survey.layout().cellBlocks();
                assertEquals(c.veins().get(0).spacing(), 3 * cb, players + " players: spacing was worked out for another cell size");
                List<int[]> cells = new ArrayList<>();
                for (var e : plan.veinChunks().entrySet()) {
                    for (long ch : e.getValue()) {
                        int bx = (int) (ch >> 32) * 16 + 8, bz = (int) ch * 16 + 8;
                        cells.add(new int[] {Math.floorDiv(bx, cb), Math.floorDiv(bz, cb)});
                    }
                }
                for (int i = 0; i < cells.size(); i++) {
                    for (int j = i + 1; j < cells.size(); j++) {
                        int gap = Math.max(Math.abs(cells.get(i)[0] - cells.get(j)[0]), Math.abs(cells.get(i)[1] - cells.get(j)[1]));
                        assertTrue(gap >= 3, players + " players, seed " + seed + ": two veins " + gap + " cells apart");
                    }
                }
            }
        }
    }

    @Test
    void veinsFollowTheirListInOrder() {
        ContinentPlan plan = ContinentPlan.create(20261127L, PlannerConfig.forPlayers(16, 1.0, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS));
        // 16 players: coal has 12 veins over a 6-biome list, so every biome on it gets coal.
        assertEquals(6, plan.veinBiomes("coal").size(), plan.veinBiomes("coal").toString());
    }

    @Test
    void oldWorldsKeepTheirPlacement() {
        VeinSpec old = PresetText.parseVein("coal 6 16 4 0.500 2500 minecraft:swamp,minecraft:plains");
        assertEquals(0, old.spacing());
        VeinSpec spaced = PresetText.parseVein(PresetText.format(old.withSpacing(192)));
        assertEquals(192, spaced.spacing());
        assertEquals(List.of("minecraft:swamp", "minecraft:plains"), spaced.homes());
    }
}
