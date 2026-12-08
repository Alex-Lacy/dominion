package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.ClaimPricing;
import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.PriceConfig;
import io.github.alexlacy.dominion.core.Scarcity;
import io.github.alexlacy.dominion.core.TributePicker;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The combined supply spec (wild homes, the emerald and redstone vein, the frozen start): every tribute good has a
 * source in its biome, nothing finite is asked for, the mixed vein's goods follow the veins, and thin biomes borrow.
 */
class SupplySpecTest {
    /**
     * Open goods (no homes in the scarcity data) that tribute lists ask for, and the biomes where they occur
     * naturally, from the supply audit's supply.py (vanilla 26.3 features and spawns). Everything homed is supplied
     * at its homes: logs and ground blocks generate there, crops come from wild patches or vanilla, animals spawn
     * only at home, ice freezes in the frozen band and fish bite at their homes.
     */
    static final Map<String, Set<String>> OPEN_SOURCES = Map.of(
            "minecraft:red_mushroom", Set.of("minecraft:dark_forest", "minecraft:mushroom_fields", "minecraft:old_growth_spruce_taiga",
                    "minecraft:old_growth_pine_taiga", "minecraft:swamp"),
            "minecraft:brown_mushroom", Set.of("minecraft:dark_forest", "minecraft:mushroom_fields", "minecraft:old_growth_spruce_taiga",
                    "minecraft:old_growth_pine_taiga", "minecraft:swamp"),
            "minecraft:gravel", Set.of("minecraft:windswept_gravelly_hills"),
            "minecraft:flint", Set.of("minecraft:windswept_gravelly_hills"));

    static Scarcity scarcity() throws Exception {
        return ScarcityTest.scarcity();
    }

    /** Where a biome's tribute item comes from, or null if it has no source there. */
    static String source(Economy e, Scarcity s, String biome, String item) {
        Economy.Biome b = e.biome(biome);
        if (s.isOre(item) || e.oreOf(item) != null) return "ore";
        List<String> homes = s.makeHomes(item);
        if (homes != null) return Scarcity.isHome(homes, biome, b.band()) ? "home" : null;
        Set<String> open = OPEN_SOURCES.get(item);
        return open != null && open.contains(biome) ? "generates" : null;
    }

    @Test
    void everyTributeGoodHasASourceInItsBiome() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        Scarcity s = scarcity();
        StringBuilder missing = new StringBuilder();
        for (Economy.Biome b : e.biomes().values()) {
            if (!b.kind().equals("land")) continue;
            for (String item : b.tribute()) if (source(e, s, b.id(), item) == null) missing.append(b.id()).append(':').append(item).append(' ');
        }
        assertTrue(missing.isEmpty(), "tribute goods with no source in their biome: " + missing);
        // The ones supply.py found with no source, or only a slow one, before this change.
        assertEquals("home", source(e, s, "minecraft:bamboo_jungle", "minecraft:cocoa_beans"), "wild cocoa in bamboo jungle");
        assertEquals("home", source(e, s, "minecraft:pale_garden", "minecraft:pale_moss_block"));
        assertEquals("home", source(e, s, "minecraft:stony_peaks", "minecraft:white_wool"), "sheep spawn in stony peaks");
        assertEquals("home", source(e, s, "minecraft:stony_peaks", "minecraft:mutton"), "sheep and goats in stony peaks");
        assertEquals("home", source(e, s, "minecraft:snowy_slopes", "minecraft:rabbit_hide"));
        for (String peak : new String[] {"minecraft:frozen_peaks", "minecraft:jagged_peaks"}) {
            for (String item : new String[] {"minecraft:mutton", "minecraft:ice", "minecraft:salmon"}) {
                assertEquals("home", source(e, s, peak, item), item + " in " + peak);
            }
            assertFalse(e.biome(peak).tribute().contains("minecraft:rabbit_hide"), "no rabbits on the high peaks");
        }
        assertFalse(e.biome("minecraft:stony_peaks").tribute().contains("minecraft:feather"), "no chickens in stony peaks");
    }

    @Test
    void noFiniteGoodInAnyTribute() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        assertTrue(e.finite("minecraft:calcite"), "calcite never renews");
        assertFalse(e.finite("minecraft:goat_horn"), "goat horns renew through breeding");
        for (Economy.Biome b : e.biomes().values()) {
            for (String item : b.tribute()) assertFalse(e.finite(item), b.id() + " asks for finite " + item);
        }
        for (int players : new int[] {1, 4, 16}) {
            ContinentPlan plan = ContinentPlan.create(11, RandomOreHomesTest.world(players, OreHomes.RANDOM));
            assertTrue(world(plan, e, scarcity()).problems().isEmpty(), players + " players");
        }
    }

    static Economy world(ContinentPlan plan, Economy e, Scarcity s) {
        Map<String, List<String>> veins = new LinkedHashMap<>();
        for (VeinSpec v : plan.config().veins()) veins.put(v.name(), plan.veinBiomes(v.name()));
        return e.withOreTributes(veins, s.veinGoods());
    }

    @Test
    void theMixedVeinsGoodsComeOnlyWhereAVeinIs() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        Scarcity s = scarcity();
        assertEquals(List.of("minecraft:redstone", "minecraft:redstone_block", "minecraft:emerald"), s.veinGoods().get("redstone"));
        // No static list names emerald or redstone any more: they come with the vein.
        for (Economy.Biome b : e.biomes().values()) {
            for (String g : s.veinGoods().get("redstone")) assertFalse(b.tribute().contains(g), b.id() + " lists " + g);
        }
        Set<String> mountains = Set.of("minecraft:windswept_hills", "minecraft:windswept_gravelly_hills", "minecraft:windswept_forest",
                "minecraft:meadow", "minecraft:cherry_grove", "minecraft:stony_peaks");
        for (OreHomes mode : new OreHomes[] {OreHomes.RANDOM, OreHomes.FIXED}) {
            for (int players : new int[] {1, 2, 4, 8, 16}) {
                for (long seed = 1; seed <= 3; seed++) {
                    ContinentPlan plan = ContinentPlan.create(seed, RandomOreHomesTest.world(players, mode));
                    List<String> veins = plan.veinBiomes("redstone").stream().map(x -> x.contains(":") ? x : "minecraft:" + x).toList();
                    assertTrue(mountains.containsAll(veins), mode + " " + players + " players: redstone in " + veins);
                    Economy w = world(plan, e, s);
                    for (Economy.Biome b : w.biomes().values()) {
                        boolean vein = veins.contains(b.id());
                        for (String g : List.of("minecraft:redstone", "minecraft:redstone_block", "minecraft:emerald")) {
                            assertEquals(vein, b.tribute().contains(g), mode + " " + players + " players, seed " + seed + ": " + b.id() + " and " + g);
                        }
                        // One vein's goods are one resource.
                        if (vein) assertEquals("vein:redstone", w.resource("minecraft:emerald"));
                    }
                }
            }
        }
    }

    @Test
    void theEmeraldHeartIsAboutFortyFivePercent() {
        assertEquals(0.7, OreEconomy.emeraldShare(0), 1e-9);
        assertEquals(0.2, OreEconomy.emeraldShare(1), 1e-9);
        // Ore density falls as 1 - r^2 from the spine; weight each shell by its area.
        double ore = 0, emerald = 0;
        for (int i = 0; i < 10000; i++) {
            double r = (i + 0.5) / 10000, w = r * r * (1 - r * r);
            ore += w;
            emerald += w * OreEconomy.emeraldShare(r * r);
        }
        assertEquals(250.0 / 550, emerald / ore, 0.02);
        assertEquals(550, OreEconomy.blocksPerPlayer("redstone"), "300 redstone and 250 emerald blocks a player");
        assertEquals(0, OreEconomy.blocksPerPlayer("emerald"), "emerald has no veins of its own");
    }

    @Test
    void thinBiomesBorrow() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        // The static list: copper's goods (one resource) and sheep (mutton and wool, one resource).
        assertEquals(2, e.resources("minecraft:stony_peaks"), e.biome("minecraft:stony_peaks").tribute().toString());
        Economy bare = e.withOreTributes(Map.of("copper", List.of()), scarcity().veinGoods());
        assertEquals(1, bare.resources("minecraft:stony_peaks"), "without a vein, stony peaks has only sheep and goats");
        for (String peak : new String[] {"minecraft:frozen_peaks", "minecraft:jagged_peaks", "minecraft:snowy_slopes"}) {
            assertTrue(e.resourcesWithoutVeins(peak) >= 3, peak + " is no longer thin");
        }
        TributePicker picker = new TributePicker(bare, new ClaimPricing(PriceConfig.defaults()));
        // Half the cells in stony peaks (1 resource), half in plains: stony peaks carries 1/3 of its half.
        Map<String, Double> shares = picker.localShares(List.of(Map.entry("minecraft:stony_peaks", 10), Map.entry("minecraft:plains", 10)));
        assertEquals(0.5 / 3, shares.get("minecraft:stony_peaks"), 1e-9);
        assertEquals(1 - 0.5 / 3, shares.get("minecraft:plains"), 1e-9);
        // Every biome thin: the plain split by cells.
        shares = picker.localShares(List.of(Map.entry("minecraft:stony_peaks", 3)));
        assertEquals(1.0, shares.get("minecraft:stony_peaks"), 1e-9);
        // No thin biome: unchanged.
        shares = picker.localShares(List.of(Map.entry("minecraft:plains", 3), Map.entry("minecraft:forest", 1)));
        assertEquals(0.75, shares.get("minecraft:plains"), 1e-9);
    }
}
