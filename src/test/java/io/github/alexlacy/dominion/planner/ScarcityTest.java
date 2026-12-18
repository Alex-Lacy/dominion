package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.Scarcity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The scarcity preset on real planned worlds: every band can feed itself, and each region is short of something. */
class ScarcityTest {
    static Scarcity scarcity() throws Exception {
        return Scarcity.parse(Files.readString(Path.of("src/main/resources/data/dominion/economy/scarcity.txt")));
    }

    @Test
    void presetParsesAndCoversTheGrowthTable() throws Exception {
        Scarcity s = scarcity();
        assertNotNull(s.growHomes("minecraft:wheat"));
        assertNotNull(s.growHomes("minecraft:jungle_sapling"));
        assertNotNull(s.breedHomes("minecraft:cow"));
        assertNotNull(s.breedHomes("minecraft:bee"));
        assertNull(s.growHomes("minecraft:kelp"), "kelp is open");
        assertNull(s.breedHomes("minecraft:horse"), "horses are open");
        for (String a : new String[] {"minecraft:mooshroom", "minecraft:turtle", "minecraft:sniffer", "minecraft:frog", "minecraft:hoglin"}) {
            assertNotNull(s.breedHomes(a), a + " should breed only at home");
            assertFalse(s.animals().containsKey(a), a + " is not a staple food");
        }
        assertNotNull(s.itemHomes("minecraft:diamond"), "diamonds only from their vein homes");
        for (String block : Scarcity.GROWS_AS.keySet()) {
            String item = Scarcity.GROWS_AS.get(block);
            assertTrue(s.items().containsKey(item) || s.crops().containsKey(item), block + " grows as " + item + ", which the preset doesn't home");
        }
    }

    /** The plants that grow wild in each cave biome, which must be able to grow (and be picked) in that cave. */
    static final Map<String, String[]> CAVE_PLANTS = Map.of(
            "minecraft:lush_caves", new String[] {"minecraft:cave_vines", "minecraft:cave_vines_plant", "minecraft:azalea", "minecraft:flowering_azalea"});

    /** Cave-only goods that drop or are caught in the cave, which must not be filtered there. */
    static final Map<String, String[]> CAVE_GOODS = Map.of(
            "minecraft:lush_caves", new String[] {"minecraft:glow_berries", "minecraft:tropical_fish", "minecraft:moss_block"});

    @Test
    void cavePlantsAreHomedInTheirCave() throws Exception {
        Scarcity s = scarcity();
        for (var e : CAVE_PLANTS.entrySet()) {
            assertTrue(Scarcity.CAVE_BIOMES.contains(e.getKey()), e.getKey() + " isn't a cave biome");
            for (String plant : e.getValue()) {
                var homes = s.growHomes(plant);
                assertTrue(homes == null || Scarcity.caveHome(homes, e.getKey()), plant + " can't grow in " + e.getKey() + ": " + homes);
            }
        }
        for (var e : CAVE_GOODS.entrySet()) {
            for (String item : e.getValue()) {
                var homes = s.itemHomes(item);
                assertTrue(homes == null || Scarcity.caveHome(homes, e.getKey()), item + " is filtered in " + e.getKey() + ": " + homes);
            }
        }
        // Azalea keeps oak's homes on the surface as well.
        assertTrue(s.growHomes("minecraft:azalea").containsAll(s.itemHomes("minecraft:oak_log")), "azalea lost oak's homes");
        // A cave home is only for blocks in the cave: the land above isn't a glow berry home for it.
        assertFalse(Scarcity.caveHome(s.growHomes("minecraft:cave_vines"), "minecraft:plains"));
    }

    @Test
    void everyRegionCanFeedItselfAndLacksSomething() throws Exception {
        Scarcity s = scarcity();
        Economy eco = ClaimSurveyTest.economy();
        for (long seed : new long[] {1, 2, 3}) {
            ContinentPlan plan = ContinentPlan.create(seed, PlannerConfig.defaults());
            HomeLocator homes = new HomeLocator(plan, eco);
            for (Region r : plan.regions()) {
                int food = 0, missing = 0;
                for (var e : s.crops().entrySet()) {
                    if (homes.isHome(e.getValue(), r.x(), r.z())) food++; else missing++;
                }
                for (var e : s.animals().entrySet()) {
                    if (homes.isHome(e.getValue(), r.x(), r.z())) food++; else missing++;
                }
                assertTrue(food >= 2, r.biome() + " can only raise " + food + " staple foods");
                assertTrue(missing >= 3, r.biome() + " lacks only " + missing + " staples, nothing to trade for");
            }
        }
    }

    @Test
    void cropsFollowTheirBands() throws Exception {
        Scarcity s = scarcity();
        ContinentPlan plan = ContinentPlan.create(4, PlannerConfig.defaults());
        HomeLocator homes = new HomeLocator(plan, ClaimSurveyTest.economy());
        Map<String, Region> by = new HashMap<>();
        plan.regions().forEach(r -> by.put(r.biome(), r));
        Region jungle = by.get("minecraft:jungle"), snowy = by.get("minecraft:snowy_plains"), desert = by.get("minecraft:desert");
        assertTrue(homes.isHome(s.growHomes("minecraft:melon_stem"), jungle.x(), jungle.z()));
        assertFalse(homes.isHome(s.growHomes("minecraft:wheat"), jungle.x(), jungle.z()));
        assertTrue(homes.isHome(s.growHomes("minecraft:potatoes"), snowy.x(), snowy.z()));
        assertFalse(homes.isHome(s.growHomes("minecraft:melon_stem"), snowy.x(), snowy.z()));
        assertTrue(homes.isHome(s.growHomes("minecraft:cactus"), desert.x(), desert.z()));
        assertFalse(homes.isHome(s.growHomes("minecraft:cactus"), snowy.x(), snowy.z()));
        assertEquals("frozen", homes.at(snowy.x(), snowy.z()).band());
    }

    @Test
    void everySettlerKitHasAFoodThatLastsAtHome() throws Exception {
        // Mirrors claims.SettlerKit: a crop from this list, or a pair of these animals, that is at home here.
        String[] crops = {"minecraft:wheat", "minecraft:potato", "minecraft:carrot", "minecraft:beetroot", "minecraft:melon", "minecraft:sweet_berries", "minecraft:glow_berries"};
        String[] animals = {"minecraft:chicken", "minecraft:sheep", "minecraft:cow", "minecraft:pig", "minecraft:rabbit"};
        Scarcity s = scarcity();
        for (int players : new int[] {1, 4, 16}) {
            ContinentPlan plan = ContinentPlan.create(9, PlannerConfig.forPlayers(players, 1, 0.55, 1, 1, DefaultPreset.REGIONS, DefaultPreset.VEINS));
            HomeLocator homes = new HomeLocator(plan, ClaimSurveyTest.economy());
            java.util.List<Region> all = new java.util.ArrayList<>(plan.regions());
            all.addAll(plan.islands());
            for (Region r : all) {
                boolean food = false;
                for (String c : crops) food |= homes.isHome(s.crops().get(c), r.x(), r.z());
                for (String a : animals) food |= homes.isHome(s.breedHomes(a), r.x(), r.z());
                assertTrue(food, players + " players: a settler in " + r.biome() + " (" + homes.at(r.x(), r.z()) + ") gets no food that lasts");
            }
        }
    }
}
