package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.Scarcity;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The per-ore world options and tin: which vein types a world gets, and what its tributes may ask for. */
class OreChoiceTest {
    private static List<String> names(List<OreVeinType> types) {
        return types.stream().map(OreVeinType::name).toList();
    }

    @Test
    void tinJoinsOnlyWithATinMod() {
        assertEquals(List.of("coal", "iron", "copper", "gold", "redstone", "lapis", "diamond"),
                names(OreChoice.select(DefaultPreset.VEINS, false, Set.of())));
        assertEquals(List.of("coal", "iron", "copper", "gold", "redstone", "lapis", "diamond", "tin"),
                names(OreChoice.select(DefaultPreset.VEINS, true, Set.of())));
        assertEquals(500, DefaultPreset.TIN.blocksPerPlayer(), "200 tin a player, 1 per block, 2.5x supply");
        assertEquals(OreVeinType.Pool.LIST, DefaultPreset.TIN.pool());
        assertEquals(24, (int) OreEconomy.VEIN_DEPTH.get("tin"));
    }

    @Test
    void tinVeinsGrowLikeTheOtherRareOres() {
        int[][] expected = {{1, 1}, {2, 1}, {4, 2}, {8, 3}, {16, 4}};
        for (int[] pe : expected) {
            var c = PlannerConfig.forPlayers(pe[0], 1.0, 0.55, 1, 1, 1, 1, OreHomes.RANDOM, DefaultPreset.REGIONS,
                    OreChoice.select(DefaultPreset.VEINS, true, Set.of()));
            int tin = c.veins().stream().filter(v -> v.name().equals("tin")).mapToInt(VeinSpec::count).sum();
            assertEquals(pe[1], tin, pe[0] + " players");
        }
    }

    @Test
    void anOreSwitchedOffGetsNoVeins() {
        for (String ore : OreChoice.ORES) {
            List<OreVeinType> types = OreChoice.select(DefaultPreset.VEINS, true, Set.of(ore));
            assertFalse(names(types).contains(ore), ore);
            var plan = ContinentPlan.create(3, PlannerConfig.forPlayers(4, 1.0, 0.55, 1, 1, 1, 1, OreHomes.RANDOM, DefaultPreset.REGIONS, types));
            assertTrue(plan.problems().isEmpty(), ore + " off: " + plan.problems());
            assertTrue(plan.veinChunks().getOrDefault(ore, Set.of()).isEmpty(), ore + " off but placed");
            assertEquals(types.size(), plan.veinChunks().values().stream().filter(s -> !s.isEmpty()).count(), ore + " off: every other ore placed");
        }
    }

    @Test
    void noTributeAsksForAnOreThatsOff() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        Scarcity s = ScarcityTest.scarcity();
        assertEquals(List.of("dominionhelper:raw_tin", "dominionhelper:tin_ingot", "dominionhelper:tin_block", "dominionhelper:tin_nugget"),
                s.veinGoods().get("tin"));
        for (String ore : OreChoice.ORES) {
            List<OreVeinType> types = OreChoice.select(DefaultPreset.VEINS, true, Set.of(ore));
            var plan = ContinentPlan.create(5, PlannerConfig.forPlayers(4, 1.0, 0.55, 1, 1, 1, 1, OreHomes.RANDOM, DefaultPreset.REGIONS, types));
            Map<String, List<String>> placed = new LinkedHashMap<>();
            for (VeinSpec v : plan.config().veins()) placed.put(v.name(), plan.veinBiomes(v.name()));
            Economy world = e.forWorld(placed, s.veinGoods());
            for (Economy.Biome b : world.biomes().values()) {
                for (String t : b.tribute()) assertFalse(ore.equals(world.oreOf(t)), ore + " is off but " + b.id() + " asks for " + t);
            }
        }
    }

    @Test
    void tinGoodsComeOnlyWhereATinVeinIs() throws Exception {
        Economy e = ClaimSurveyTest.economy();
        Scarcity s = ScarcityTest.scarcity();
        var plan = ContinentPlan.create(7, PlannerConfig.forPlayers(4, 1.0, 0.55, 1, 1, 1, 1, OreHomes.RANDOM, DefaultPreset.REGIONS,
                OreChoice.select(DefaultPreset.VEINS, true, Set.of())));
        List<String> tinBiomes = plan.veinBiomes("tin");
        assertEquals(2, tinBiomes.size(), "2 tin veins at 4 players");
        for (String b : tinBiomes) assertTrue(DefaultPreset.TIN.homes().contains(b.contains(":") ? b : "minecraft:" + b), b);
        Map<String, List<String>> placed = new LinkedHashMap<>();
        for (VeinSpec v : plan.config().veins()) placed.put(v.name(), plan.veinBiomes(v.name()));
        Economy world = e.forWorld(placed, s.veinGoods());
        for (Economy.Biome b : world.biomes().values()) {
            boolean holds = tinBiomes.stream().anyMatch(t -> (t.contains(":") ? t : "minecraft:" + t).equals(b.id()));
            assertEquals(holds, b.tribute().contains("dominionhelper:tin_ingot"), b.id());
        }
        // Without a tin mod, the world has no tin vein and no tribute asks for tin.
        var noTin = ContinentPlan.create(7, PlannerConfig.forPlayers(4, 1.0, 0.55, 1, 1, 1, 1, OreHomes.RANDOM, DefaultPreset.REGIONS, DefaultPreset.VEINS));
        Map<String, List<String>> placed7 = new LinkedHashMap<>();
        for (VeinSpec v : noTin.config().veins()) placed7.put(v.name(), noTin.veinBiomes(v.name()));
        for (Economy.Biome b : e.forWorld(placed7, s.veinGoods()).biomes().values()) {
            assertFalse(b.tribute().stream().anyMatch(t -> t.contains("tin_")), b.id());
        }
    }
}
