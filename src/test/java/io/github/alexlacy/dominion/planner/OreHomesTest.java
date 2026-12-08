package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.Scarcity;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Ore items (iron golem drops, smithing villagers' iron) are at home only where this world placed a vein of their
 * ore, not in every biome on the ore's list: a biome that would get iron only on a bigger world gives none.
 */
class OreHomesTest {
    @Test
    void oreHomesFollowPlacedVeins() throws Exception {
        Scarcity s = ScarcityTest.scarcity();
        for (int players : new int[] {1, 4}) {
            ContinentPlan plan = ContinentPlan.create(7, ClaimSurveyTest.world(players, 1.0));
            HomeLocator loc = new HomeLocator(plan, ClaimSurveyTest.economy());
            List<String> placed = plan.veinBiomes("iron");
            List<String> list = s.itemHomes("minecraft:iron_ingot");
            assertTrue(placed.size() < list.size(), players + " players: iron has a vein in every biome on its list " + placed);
            for (String item : new String[] {"minecraft:iron_ingot", "minecraft:raw_iron", "minecraft:iron_nugget", "minecraft:iron_block"}) {
                List<String> here = loc.homesHere(item, s);
                assertEquals(placed.size(), here.size(), players + " players, " + item + ": " + here + " vs placed " + placed);
                for (String biome : list) {
                    Region r = plan.regions().stream().filter(x -> x.biome().equals(biome)).findFirst().orElse(null);
                    if (r == null || !plan.biomeAt(r.x(), r.z()).equals(biome)) continue;
                    boolean vein = placed.contains(biome) || placed.contains(biome.substring(biome.indexOf(':') + 1));
                    assertEquals(vein, loc.isHome(here, r.x(), r.z()), players + " players: " + item + " at home in " + biome + " is wrong (vein there: " + vein + ")");
                }
            }
            // Items that aren't ores keep the preset's homes.
            assertEquals(s.itemHomes("minecraft:oak_log"), loc.homesHere("minecraft:oak_log", s));
            // Emerald is an ore good of the redstone vein for tributes, but its drops, loot and trades stay open.
            assertTrue(s.isOre("minecraft:emerald"));
            assertNull(loc.homesHere("minecraft:emerald", s), "emerald drops and trades everywhere");
            // Redstone itself follows the placed veins (clerics sell it only where a vein is).
            assertEquals(plan.veinBiomes("redstone").size(), loc.homesHere("minecraft:redstone", s).size());
        }
    }
}
