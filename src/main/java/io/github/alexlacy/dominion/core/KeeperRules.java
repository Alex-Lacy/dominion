package io.github.alexlacy.dominion.core;

/**
 * The plain arithmetic behind the two keepers (mobs.keepers): how far out to sea a player is, when the
 * Keeper of the Sea calls and comes, how strong the next one is, and how the Keeper of the Void picks a
 * spot beside its prey. Pure Java so it's unit-tested.
 */
public final class KeeperRules {
    private KeeperRules() {}

    /**
     * Blocks beyond the coast: distance from the continent's centre (0, 0) less its radius. Negative on the
     * continent. The coast wanders a little, and the offshore island sits within about 2 radii of the centre,
     * so the thresholds below (1.5 and 2 continent widths past the coast by default) are always open sea.
     */
    public static double offshore(double x, double z, double continentRadius) {
        return Math.sqrt(x * x + z * z) - continentRadius;
    }

    /** Offshore distance at which the keeper comes: widths times the continent's width (2 x radius). */
    public static double spawnDistance(double continentRadius, double widths) {
        return widths * 2 * continentRadius;
    }

    /** Offshore distance at which its call is first heard. */
    public static double callDistance(double continentRadius, double spawnWidths, double callFraction) {
        return spawnDistance(continentRadius, spawnWidths) * callFraction;
    }

    /**
     * Stat multiplier for the next Keeper of the Sea: doubles once for every killsPerDoubling kills, stacking
     * (3 kills: x2, 6: x4, 9: x8), capped at maxDoublings doublings.
     */
    public static int strength(int kills, int killsPerDoubling, int maxDoublings) {
        if (kills <= 0 || killsPerDoubling <= 0) return 1;
        int doublings = Math.min(Math.max(0, maxDoublings), Math.min(30, kills / killsPerDoubling));
        return 1 << doublings;
    }

    /** Ticks of cooldown left, never negative. */
    public static long cooldownLeft(long now, long until) {
        return Math.max(0, until - now);
    }

    /**
     * A point dist blocks further out to sea than (x, z), along the line from the centre: where the Keeper of
     * the Sea calls from and rises. At the very centre (no direction) it goes east.
     */
    public static double[] seaward(double x, double z, double dist) {
        double len = Math.sqrt(x * x + z * z);
        if (len < 1e-6) return new double[] {x + dist, z};
        return new double[] {x + x / len * dist, z + z / len * dist};
    }

    /** The lowest y the Keeper of the Void may stand at: the Nether roof (the dimension's logical height) unless set. */
    public static int ceiling(int configured, int logicalHeight) {
        return configured >= 0 ? configured : logicalHeight;
    }
}
