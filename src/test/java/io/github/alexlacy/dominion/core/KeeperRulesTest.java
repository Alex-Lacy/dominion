package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class KeeperRulesTest {
    @Test
    void offshoreIsMeasuredFromTheCoast() {
        assertEquals(-650, KeeperRules.offshore(0, 0, 650), 1e-9);
        assertEquals(0, KeeperRules.offshore(650, 0, 650), 1e-9);
        assertEquals(1300, KeeperRules.offshore(0, -1950, 650), 1e-9);
    }

    @Test
    void aFullWidthOutItComesAndAtThreeQuartersItCalls() {
        assertEquals(1300, KeeperRules.spawnDistance(650, 1.0), 1e-9);
        assertEquals(975, KeeperRules.callDistance(650, 1.0, 0.75), 1e-9);
    }

    @Test
    void strengthDoublesEveryThreeKillsAndStacks() {
        assertEquals(1, KeeperRules.strength(0, 3, 3));
        assertEquals(1, KeeperRules.strength(2, 3, 3));
        assertEquals(2, KeeperRules.strength(3, 3, 3));
        assertEquals(2, KeeperRules.strength(5, 3, 3));
        assertEquals(4, KeeperRules.strength(6, 3, 3));
        assertEquals(8, KeeperRules.strength(9, 3, 3));
        assertEquals(8, KeeperRules.strength(40, 3, 3), "capped at 3 doublings");
        assertEquals(1, KeeperRules.strength(40, 3, 0), "no doubling at all");
        assertEquals(1, KeeperRules.strength(40, 0, 3), "0 kills per doubling switches it off");
        assertEquals(1 << 30, KeeperRules.strength(Integer.MAX_VALUE, 1, 99), "never overflows");
    }

    @Test
    void cooldownNeverGoesNegative() {
        assertEquals(100, KeeperRules.cooldownLeft(900, 1000));
        assertEquals(0, KeeperRules.cooldownLeft(1200, 1000));
    }

    @Test
    void seawardPointsAwayFromTheCentre() {
        assertArrayEquals(new double[] {2064, 0}, KeeperRules.seaward(2000, 0, 64), 1e-9);
        assertArrayEquals(new double[] {-30, -40}, KeeperRules.seaward(-3, -4, 45), 1e-9);
        assertArrayEquals(new double[] {64, 0}, KeeperRules.seaward(0, 0, 64), 1e-9);
    }

    @Test
    void ceilingIsTheNetherRoofUnlessSet() {
        assertEquals(128, KeeperRules.ceiling(-1, 128));
        assertEquals(200, KeeperRules.ceiling(200, 128));
    }
}
