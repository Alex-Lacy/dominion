package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.Economy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Random ore homes: seeded, better spaced than the ordered lists, every band gets ore, and tributes follow the veins. */
class RandomOreHomesTest {
    static PlannerConfig world(int players, OreHomes mode) {
        return PlannerConfig.forPlayers(players, 1.0, 0.55, 1.0, 1.0, 1.0, OreEconomy.DEFAULT_UPRIGHT, mode, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    /** The default veins before the emerald and redstone vein (beta.46): what worlds saved until then hold. */
    static final List<OreVeinType> OLD_VEINS = List.of(
            old("coal", 6, "minecraft:plains", "minecraft:old_growth_pine_taiga", "minecraft:swamp", "minecraft:sunflower_plains", "minecraft:taiga", "minecraft:mangrove_swamp"),
            old("iron", 4, "minecraft:badlands", "minecraft:windswept_hills", "minecraft:old_growth_birch_forest", "minecraft:windswept_gravelly_hills", "minecraft:eroded_badlands", "minecraft:birch_forest"),
            old("copper", 3, "minecraft:stony_peaks", "minecraft:mangrove_swamp", "minecraft:windswept_savanna", "minecraft:meadow", "minecraft:sparse_jungle", "minecraft:savanna"),
            old("gold", 2, "minecraft:wooded_badlands", "minecraft:jagged_peaks", "minecraft:eroded_badlands", "minecraft:frozen_peaks"),
            old("redstone", 2, "minecraft:desert", "minecraft:dark_forest", "minecraft:savanna_plateau", "minecraft:pale_garden"),
            old("lapis", 2, "minecraft:snowy_slopes", "minecraft:jungle", "minecraft:grove", "minecraft:sparse_jungle"),
            old("diamond", 2, "minecraft:snowy_plains", "minecraft:bamboo_jungle", "minecraft:old_growth_spruce_taiga", "minecraft:ice_spikes"));

    private static OreVeinType old(String name, int veinsFor4, String... homes) {
        // Redstone was 600 a season at 4.5 a block: 334 blocks a player.
        return new OreVeinType(name, List.of(homes), veinsFor4, name.equals("redstone") ? 334 : OreEconomy.blocksPerPlayer(name));
    }

    static String fingerprint(ContinentPlan plan) {
        StringBuilder sb = new StringBuilder();
        for (VeinSpec v : plan.config().veins()) sb.append(v.name()).append(new TreeSet<>(plan.veinChunks().get(v.name()))).append(plan.veinBiomes(v.name()));
        return sb.toString();
    }

    @Test
    void sameSeedAndSettingsGiveTheSameVeinBiomes() {
        for (int players : new int[] {2, 4}) {
            String a = fingerprint(ContinentPlan.create(77L, world(players, OreHomes.RANDOM)));
            String b = fingerprint(ContinentPlan.create(77L, world(players, OreHomes.RANDOM)));
            assertEquals(a, b, players + " players");
            assertFalse(a.equals(fingerprint(ContinentPlan.create(78L, world(players, OreHomes.RANDOM)))), "another seed, other veins");
        }
    }

    @Test
    void savedWorldsRebuildTheirVeins() {
        // A world saved before the setting: its veins written out, no mode. It must rebuild the placement it was made
        // with (fingerprints taken from the code before random ore homes, commit f260891).
        Map<Integer, Integer> before = Map.of(2, 1085139302, 4, 1737637681, 16, -245732302);
        for (var e : before.entrySet()) {
            PlannerConfig made = PlannerConfig.forPlayers(e.getKey(), 1.0, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, OLD_VEINS);
            PlannerConfig saved = new PlannerConfig(made.regionSizeBlocks(), made.landFractionOfBorder(), made.regions(),
                    PresetText.parseVeins(PresetText.formatVeins(made.veins())));
            assertEquals(OreHomes.FIXED, saved.oreHomes());
            assertEquals((int) e.getValue(), fingerprint(ContinentPlan.create(20261205L, saved)).hashCode(), e.getKey() + " players: an old world's veins moved");
        }
        // A random world saves its pool written out and its mode; read back, it rebuilds the same veins.
        PlannerConfig made = world(4, OreHomes.RANDOM);
        PlannerConfig saved = new PlannerConfig(made.regionSizeBlocks(), made.landFractionOfBorder(), made.regions(),
                PresetText.parseVeins(PresetText.formatVeins(made.veins())), OreHomes.parse(OreHomes.RANDOM.id()));
        assertEquals(fingerprint(ContinentPlan.create(5L, made)), fingerprint(ContinentPlan.create(5L, saved)));
        // A world saved as random1 (beta.42 to beta.46) keeps the version 1 solver: no thin-biome tiebreak, so its
        // veins stay where they were (fingerprints taken from the code at d787d82).
        Map<Integer, Integer> random1 = Map.of(2, 1966971544, 4, -1472429957, 16, -1555739527);
        for (var e : random1.entrySet()) {
            PlannerConfig v1 = PlannerConfig.forPlayers(e.getKey(), 1.0, 0.55, 1.0, 1.0, 1.0, OreEconomy.DEFAULT_UPRIGHT,
                    OreHomes.parse("random1"), DefaultPreset.REGIONS, OLD_VEINS);
            assertEquals(OreHomes.RANDOM_V1, v1.oreHomes());
            assertEquals((int) e.getValue(), fingerprint(ContinentPlan.create(20261208L, v1)).hashCode(), e.getKey() + " players: a random1 world's veins moved");
        }
    }

    @Test
    void poolsStayInTheirBandsAndSkipDeniedBiomes() {
        Map<String, Band> band = new LinkedHashMap<>();
        for (RegionSpec r : DefaultPreset.REGIONS) band.put(r.biome(), r.band());
        for (OreVeinType t : DefaultPreset.VEINS) {
            Set<Band> listed = new HashSet<>();
            for (String h : t.homes()) listed.add(band.get(h));
            List<String> pool = OreHomes.RANDOM.pool(t, DefaultPreset.REGIONS);
            assertTrue(pool.containsAll(t.homes()), t.name());
            for (String b : pool) assertTrue(listed.contains(band.get(b)), t.name() + " left its bands for " + b);
            assertEquals(t.homes(), OreHomes.FIXED.pool(t, DefaultPreset.REGIONS));
            assertEquals(t.homes(), OreHomes.LISTED.pool(t, DefaultPreset.REGIONS));
        }
        OreVeinType diamond = PresetText.parseVeinType("diamond 2 100 snowy_plains,bamboo_jungle deny=ice_spikes,jungle");
        List<String> pool = OreHomes.RANDOM.pool(diamond, DefaultPreset.REGIONS);
        assertFalse(pool.contains("minecraft:ice_spikes"));
        assertFalse(pool.contains("minecraft:jungle"));
        assertTrue(pool.contains("minecraft:snowy_slopes"));
        OreVeinType listOnly = PresetText.parseVeinType("diamond 2 100 snowy_plains,bamboo_jungle pool=list");
        assertEquals(listOnly.homes(), OreHomes.RANDOM.pool(listOnly, DefaultPreset.REGIONS));
        assertEquals("diamond 2 100 minecraft:snowy_plains,minecraft:bamboo_jungle deny=minecraft:ice_spikes,minecraft:jungle", PresetText.format(diamond));
        assertEquals(listOnly, PresetText.parseVeinType(PresetText.format(listOnly)));
    }

    /** Closest pair of veins and closest same-ore pair, as shares of the continent radius. */
    record Spacing(double closest, double sameOre) {}

    static Spacing spacing(ContinentPlan plan) {
        double r = plan.continentRadius(), closest = 1e18, same = 0;
        List<double[]> all = new ArrayList<>();
        int ores = 0;
        for (var e : plan.veinChunks().entrySet()) {
            List<double[]> mine = new ArrayList<>();
            for (long c : e.getValue()) mine.add(new double[] {ContinentPlan.unpackX(c) * 16 + 8, ContinentPlan.unpackZ(c) * 16 + 8});
            if (mine.size() >= 2) {
                double m = 1e18;
                for (int i = 0; i < mine.size(); i++) for (int j = i + 1; j < mine.size(); j++) m = Math.min(m, dist(mine.get(i), mine.get(j)));
                same += m / r;
                ores++;
            }
            all.addAll(mine);
        }
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) closest = Math.min(closest, dist(all.get(i), all.get(j)));
        return new Spacing(closest / r, ores == 0 ? 0 : same / ores);
    }

    static double dist(double[] a, double[] b) {
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }

    @Test
    void randomWorldsAreSpacedAtLeastAsWellAsTheListsAndVaried() throws Exception {
        Economy economy = ClaimSurveyTest.economy();
        for (int players : new int[] {2, 4, 8, 16}) {
            double fixedClosest = 0, fixedSame = 0, randClosest = 0, randSame = 0;
            int rerolls = 0;
            Map<String, Set<String>> variety = new LinkedHashMap<>();
            for (int s = 1; s <= 40; s++) {
                long seed = s * 7919L + players;
                ContinentPlan fixed = ContinentPlan.create(seed, world(players, OreHomes.FIXED));
                ContinentPlan rand = ContinentPlan.create(seed, world(players, OreHomes.RANDOM));
                String where = players + " players, seed " + seed;
                assertEquals(List.of(), rand.problems(), where);
                assertEquals(0, rand.spacingGivenUp(), where + ": a vein gave up its spacing");
                assertEquals(List.of(), rand.bandFloorProblems(), where);
                rerolls += rand.attempts() - 1;
                Spacing f = spacing(fixed), r = spacing(rand);
                fixedClosest += f.closest();
                fixedSame += f.sameOre();
                randClosest += r.closest();
                randSame += r.sameOre();
                for (VeinSpec v : rand.config().veins()) variety.computeIfAbsent(v.name(), k -> new TreeSet<>()).add(String.valueOf(new TreeSet<>(rand.veinBiomes(v.name()))));
                tributesFollowVeins(rand, economy, where);
            }
            assertTrue(randClosest >= fixedClosest, players + " players: closest pair " + randClosest / 40 + " < " + fixedClosest / 40);
            assertTrue(randSame >= fixedSame, players + " players: same-ore gap " + randSame / 40 + " < " + fixedSame / 40);
            assertTrue(rerolls <= 20, players + " players: " + rerolls + " re-rolls in 40 plans for the band floor");
            if (players == 4) {
                for (var e : variety.entrySet()) assertTrue(e.getValue().size() >= 10, e.getKey() + " only came in " + e.getValue().size() + " biome sets");
            }
        }
    }

    @Test
    void everyLandBiomeKeepsThreeTributeGoodsWithoutItsOre() throws Exception {
        // A random world may give a biome none of the ores its static list names: it must still have three resources
        // to ask for, or it is thin and borrows (its local share moves to the owner's other biomes, combined spec D2).
        Map<String, List<String>> none = new LinkedHashMap<>();
        for (OreVeinType t : DefaultPreset.VEINS) none.put(t.name(), List.of());
        Economy bare = ClaimSurveyTest.economy().withOreTributes(none);
        for (Economy.Biome b : bare.biomes().values()) {
            if (!b.kind().equals("land")) continue;
            int n = bare.resources(b.id());
            assertTrue(n >= 1, b.id() + " has nothing to ask for without its ore");
            assertEquals(n < Economy.THIN_BELOW, Economy.thinBiomes().contains(b.id()), b.id() + " has " + n + " resources: " + b.tribute());
        }
        assertEquals(Set.of("minecraft:stony_peaks"), Economy.thinBiomes(), "after the frozen start, only stony peaks is thin");
    }

    /** No claim asks for an ore's goods from a biome without a vein of that ore, and every biome still has goods to ask. */
    static void tributesFollowVeins(ContinentPlan plan, Economy economy, String where) {
        Map<String, List<String>> veins = new LinkedHashMap<>();
        for (VeinSpec v : plan.config().veins()) veins.put(v.name(), plan.veinBiomes(v.name()));
        Economy world = economy.withOreTributes(veins);
        for (Economy.Biome b : world.biomes().values()) {
            if (b.claimable()) assertFalse(b.tribute().isEmpty(), where + ": " + b.id() + " has nothing to pay in");
            for (String item : b.tribute()) {
                for (var e : veins.entrySet()) {
                    if (Economy.oreGood(item, e.getKey())) {
                        assertTrue(e.getValue().contains(b.id()), where + ": " + b.id() + " asks for " + item + " with no " + e.getKey() + " vein");
                    }
                }
            }
        }
        // And a biome holding a vein can be asked for that ore.
        for (var e : veins.entrySet()) {
            for (String b : e.getValue()) {
                Economy.Biome eb = world.biome(b);
                if (eb == null) continue;
                boolean any = economy.biomes().values().stream().anyMatch(x -> x.tribute().stream().anyMatch(t -> Economy.oreGood(t, e.getKey())));
                if (any) assertTrue(eb.tribute().stream().anyMatch(t -> Economy.oreGood(t, e.getKey())), where + ": " + b + " holds " + e.getKey() + " but never asks for it");
            }
        }
    }
}
