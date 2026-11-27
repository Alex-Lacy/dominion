package io.github.alexlacy.dominion.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Audit checks for ore supply: the numbers behind "fun and balance" for ore. */
class OreEconomyTest {
    private static PlannerConfig players(int n, double ore, double veinSize) {
        return PlannerConfig.forPlayers(n, 1.0, 0.55, ore, veinSize, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    @Test
    void everyGroupSizeGetsTheSameOrePerPlayer() {
        for (int n : new int[] {1, 2, 3, 4, 6, 8, 12, 16, 32, 64}) {
            for (VeinSpec v : players(n, 1.0, 1.0).veins()) {
                double perPlayer = v.oreBlocks() * (double) v.count() / n;
                double target = OreEconomy.blocksPerPlayer(v.name());
                assertEquals(1.0, perPlayer / target, 0.02, v.name() + " for " + n + " players");
            }
        }
    }

    @Test
    void supplyIsComfortablyAboveNeed() {
        OreEconomy.NEEDS.forEach((ore, need) -> {
            double items = need.blocksPerPlayer() * need.itemsPerBlock();
            assertTrue(items >= 2.4 * need.itemsPerPlayer(), ore);
        });
    }

    @Test
    void veinsAreDenseEnoughToReadAsDepositsButNeverOverfull() {
        for (int n : new int[] {1, 4, 16, 64}) {
            for (double vs : new double[] {0.5, 1.0, 2.0}) {
                PlannerConfig c = players(n, 1.0, vs);
                for (VeinSpec v : c.veins()) {
                    double d = OreEconomy.coreDensity(v);
                    assertTrue(d <= OreEconomy.MAX_CORE_DENSITY, v.name() + " needs core density " + d + " (" + n + " players, vein size " + vs + ")");
                    assertTrue(v.radius() <= 128 && v.radius() <= 0.3 * c.regionSizeBlocks() + 1, v.name() + " radius " + v.radius());
                }
            }
        }
    }

    @Test
    void oreAmountMakesVeinsRicherNotMore() {
        var base = players(4, 1.0, 1.0).veins();
        var rich = players(4, 2.0, 1.0).veins();
        for (int i = 0; i < base.size(); i++) {
            VeinSpec b = base.get(i), r = rich.get(i);
            // Richer first; a vein only splits in two when it can't hold any more ore.
            assertTrue(r.oreBlocks() > b.oreBlocks(), b.name());
            assertEquals(2.0, r.oreBlocks() * (double) r.count() / (b.oreBlocks() * (double) b.count()), 0.03, b.name());
        }
    }

    @Test
    void printsTheDefaultTable() {
        for (VeinSpec v : players(4, 1.0, 1.0).veins()) {
            System.out.printf("%-8s %d veins, %d long x %d wide x %d tall, %d ore blocks each, core density %.2f%n", v.name(),
                    v.count(), 2 * v.radius(), (int) Math.round(2 * v.radius() * v.width()), 2 * v.halfHeight(), v.oreBlocks(), OreEconomy.coreDensity(v));
        }
    }

    @Test
    void tinyWorldsStillGetTheirOre() {
        PlannerConfig c = PlannerConfig.forPlayers(1, 0.5, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS);
        for (VeinSpec v : c.veins()) {
            double perPlayer = v.oreBlocks() * (double) v.count();
            assertEquals(1.0, perPlayer / OreEconomy.blocksPerPlayer(v.name()), 0.05, v.name());
            assertTrue(OreEconomy.coreDensity(v) <= OreEconomy.MAX_CORE_DENSITY, v.name());
        }
        for (long seed = 0; seed < 10; seed++) {
            assertTrue(ContinentPlan.create(seed, c).problems().isEmpty(), "seed " + seed + ": " + ContinentPlan.create(seed, c).problems());
        }
    }

    @Test
    void veinsOfTheSameOreNeverOverlap() {
        for (long seed = 0; seed < 10; seed++) {
            ContinentPlan plan = ContinentPlan.create(seed, PlannerConfig.defaults());
            for (VeinSpec v : plan.config().veins()) {
                var chunks = plan.veinChunks().get(v.name()).stream().toList();
                for (int i = 0; i < chunks.size(); i++) {
                    for (int j = i + 1; j < chunks.size(); j++) {
                        long a = chunks.get(i), b = chunks.get(j);
                        double d = 16 * Math.hypot((int) (a >> 32) - (int) (b >> 32), (int) a - (int) b);
                        assertTrue(d >= 1.5 * v.radius() - 1, v.name() + " veins " + d + " apart, radius " + v.radius());
                    }
                }
            }
        }
    }

    /** Rare ores are contested: fewer veins than players, so not everyone can own one. */
    @Test
    void rareOresHaveFewerVeinsThanPlayers() {
        for (int n : new int[] {2, 4, 8, 16}) {
            for (VeinSpec v : players(n, 1.0, 1.0).veins()) {
                if (java.util.Set.of("diamond", "gold", "redstone", "lapis").contains(v.name())) {
                    assertTrue(v.count() < n, v.name() + ": " + v.count() + " veins for " + n + " players");
                }
            }
        }
        for (VeinSpec v : players(4, 1.0, 1.0).veins()) {
            if (v.name().equals("diamond")) assertTrue(v.count() <= 2, "diamond veins for 4: " + v.count());
        }
    }

    /** Fewer, bigger veins hold the same ore; upright veins are taller than they are long; flat ones aren't. */
    @Test
    void veinCountAndShapeSettingsKeepTheOre() {
        for (double count : new double[] {0.5, 1.0, 2.0}) {
            for (double upright : new double[] {0.0, 0.5, 1.0}) {
                PlannerConfig c = PlannerConfig.forPlayers(4, 1.0, 0.55, 1.0, 1.0, count, upright, DefaultPreset.REGIONS, DefaultPreset.VEINS);
                for (VeinSpec v : c.veins()) {
                    assertEquals(1.0, v.oreBlocks() * (double) v.count() / (4 * OreEconomy.blocksPerPlayer(v.name())), 0.02, v.name());
                    assertTrue(OreEconomy.coreDensity(v) <= OreEconomy.MAX_CORE_DENSITY, v.name());
                    assertTrue(v.radius() <= 128, v.name());
                    if (upright == 1.0) assertTrue(v.halfHeight() > v.radius(), v.name() + " should be upright: r " + v.radius() + ", h " + v.halfHeight());
                    if (upright == 0.0) assertTrue(v.halfHeight() < v.radius(), v.name() + " should be flat");
                    assertTrue(2 * v.halfHeight() <= 96, v.name() + " fits between bedrock and the surface");
                }
            }
        }
        var few = PlannerConfig.forPlayers(4, 1.0, 0.55, 1.0, 1.0, 0.5, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS).veins();
        var std = PlannerConfig.forPlayers(4, 1.0, 0.55, 1.0, 1.0, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS).veins();
        for (int i = 0; i < few.size(); i++) {
            assertTrue(few.get(i).count() <= std.get(i).count(), few.get(i).name());
            assertTrue(few.get(i).oreBlocks() >= std.get(i).oreBlocks(), few.get(i).name());
        }
    }

    @Test
    void oldWorldsKeepTheirVeins() {
        VeinSpec old = PresetText.parseVein("diamond 1 21 333 minecraft:frozen_peaks,minecraft:bamboo_jungle,minecraft:old_growth_spruce_taiga");
        assertEquals(3, old.count());
        assertEquals(OreEconomy.FLAT_WIDTH, old.width(), 1e-9);
        VeinSpec back = PresetText.parseVein(PresetText.format(old));
        assertEquals(old, back);
    }
}
