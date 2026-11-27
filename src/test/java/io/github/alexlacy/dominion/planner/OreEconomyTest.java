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
                double perPlayer = v.oreBlocks() * (double) v.perHome() * v.homes().size() / n;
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
                    double d = OreEconomy.coreDensity(v.oreBlocks(), v.radius());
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
            assertEquals(base.get(i).perHome(), rich.get(i).perHome());
            assertEquals(2.0, rich.get(i).oreBlocks() / (double) base.get(i).oreBlocks(), 0.02);
        }
    }

    @Test
    void printsTheDefaultTable() {
        for (VeinSpec v : players(4, 1.0, 1.0).veins()) {
            System.out.printf("%-8s %d veins, radius %d, %d ore blocks each, core density %.2f%n", v.name(),
                    v.perHome() * v.homes().size(), v.radius(), v.oreBlocks(), OreEconomy.coreDensity(v.oreBlocks(), v.radius()));
        }
    }
}
