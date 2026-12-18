package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContinentPlanTest {
    private static final PlannerConfig SMALL = PlannerConfig.defaults().withRegionSize(384);

    @Test
    void fiftySeedsPassEveryCheck() {
        for (long seed = 1; seed <= 50; seed++) {
            ContinentPlan plan = ContinentPlan.create(seed, SMALL);
            List<String> problems = plan.problems();
            assertTrue(problems.isEmpty(), "seed " + seed + " after " + plan.attempts() + " tries: " + problems);
        }
    }

    @Test
    void everyLandBiomeExactlyOnce() {
        ContinentPlan plan = ContinentPlan.create(42, PlannerConfig.defaults());
        long land = DefaultPreset.REGIONS.stream().filter(r -> r.kind() == RegionSpec.Kind.LAND).count();
        assertEquals(land, plan.regions().size());
        assertEquals(land, plan.regions().stream().map(Region::biome).distinct().count());
        assertEquals(1, plan.islands().size());
    }

    @Test
    void coldNorthHotSouthOceanOutside() {
        ContinentPlan plan = ContinentPlan.create(7, PlannerConfig.defaults());
        double r = plan.continentRadius();
        assertTrue(plan.biomeAt(0, 3 * r).contains("ocean"));
        assertTrue(plan.biomeAt(3 * r, 0).contains("ocean"));
        double northClimate = plan.regions().stream().filter(x -> x.band() == Band.FROZEN).mapToDouble(Region::z).average().orElseThrow();
        double southClimate = plan.regions().stream().filter(x -> x.band() == Band.ARID).mapToDouble(Region::z).average().orElseThrow();
        assertTrue(northClimate < southClimate, "frozen regions should be north of arid ones");
    }

    @Test
    void sameSeedSamePlan() {
        ContinentPlan a = ContinentPlan.create(99, SMALL), b = ContinentPlan.create(99, SMALL);
        for (int x = -2000; x <= 2000; x += 250) {
            for (int z = -2000; z <= 2000; z += 250) {
                assertEquals(a.biomeAt(x, z), b.biomeAt(x, z));
            }
        }
        assertEquals(a.veinChunks(), b.veinChunks());
    }

    @Test
    void writesMapPng() throws Exception {
        File dir = new File("build/maps");
        dir.mkdirs();
        for (long seed : new long[] {1, 2, 3}) {
            MapRenderer.write(ContinentPlan.create(seed, PlannerConfig.defaults()), 16, new File(dir, "seed-" + seed + ".png"));
        }
        assertTrue(new File(dir, "seed-1.png").length() > 0);
    }

    /** Every world size gets one guaranteed ancient city, under a mountain or peak region with no ore vein when there is one. */
    @Test
    void everyWorldGetsAnAncientCitySite() {
        int veinFree = 0, total = 0;
        for (int players : new int[] {1, 2, 4, 8, 16}) {
            for (double size : new double[] {0.5, 1}) {
                for (long seed : new long[] {7, 42, 1234}) {
                    ContinentPlan plan = ContinentPlan.create(seed, ClaimSurveyTest.world(players, size));
                    int[] site = plan.ancientCity();
                    String w = players + " players, size " + size + ", seed " + seed;
                    assertTrue(site != null, w + ": no ancient city site");
                    Region r = plan.ancientCityRegion();
                    assertTrue(r.terrain() == Terrain.MOUNTAINS || r.terrain() == Terrain.PEAKS, w + ": city under " + r.biome());
                    assertTrue(plan.landness(site[0], site[1]) > 0, w + ": city site at sea");
                    assertTrue(!plan.nearRegionCentre(site[0], site[1]), w + ": city site on a founding spot");
                    boolean vein = false;
                    for (VeinSpec v : plan.config().veins()) for (String b : plan.veinBiomes(v.name())) if ((b.contains(":") ? b : "minecraft:" + b).equals(r.biome())) vein = true;
                    total++;
                    if (!vein) veinFree++;
                    if (seed == 7) System.out.printf("%s: ancient city under %s at %d, %d (vein there %b)%n", w, r.biome(), site[0], site[1], vein);
                }
            }
        }
        assertTrue(veinFree * 2 >= total, "only " + veinFree + " of " + total + " city sites are clear of ore veins");
    }
}
