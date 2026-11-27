package io.github.alexlacy.dominion.planner;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How much ore a world holds, worked out from what players need.
 *
 * <p>For each ore: what one player uses in a season (16 weeks) of comfortable play, how many items one
 * ore block gives without Fortune, and a supply factor. Supply is 2.5x need, so there is always
 * something to trade and nobody is starved, while each ore still lives in only a few home regions;
 * scarcity comes from where ore is, not from how little there is. Total ore grows with the player
 * count, so every group size gets the same ore per player, and the total is split evenly over that
 * world's veins.
 *
 * <p>Season needs per player (items), with the main uses:
 * <ul>
 * <li>coal 1,500: smelting (1 per 8 items), torches, claim prices; charcoal can't replace it where it matters
 * <li>iron 1,200: tools and armour, buckets, rails, hoppers, anvils, iron farms are off (golems drop poppies outside home regions)
 * <li>copper 600: building blocks, lightning rods, spyglasses, bulbs
 * <li>gold 300: golden apples and carrots, powered rails, clocks
 * <li>redstone 600: contraptions, powered rails, compasses, clocks
 * <li>lapis 400: enchanting (up to 3 per enchant) and claim prices
 * <li>diamond 100: one full set of tools and armour (35), enchanting table, jukeboxes, trades and claim prices
 * </ul>
 */
public final class OreEconomy {
    /** Supply as a multiple of need. */
    public static final double SUPPLY_FACTOR = 2.5;
    /** Peak ore chance a vein aims for at its core, so a vein reads as a deposit rather than dust. */
    public static final double TARGET_CORE_DENSITY = 0.4;
    /** Share of a vein's volume that is stone (not cave or water) on average. */
    public static final double STONE_SHARE = 0.85;
    /** Average ore chance over a vein's ellipsoid is this times the peak (integral of 1 - r^2 over a ball). */
    public static final double PROFILE_MEAN = 0.4;
    /** Highest peak chance allowed; a vein that would need more is too small for its ore. */
    public static final double MAX_CORE_DENSITY = 0.9;

    /** Need per player per season (items) and items per ore block without Fortune. */
    public record Need(int itemsPerPlayer, double itemsPerBlock) {
        public int blocksPerPlayer() {
            return (int) Math.ceil(itemsPerPlayer * SUPPLY_FACTOR / itemsPerBlock);
        }
    }

    public static final Map<String, Need> NEEDS = new LinkedHashMap<>();

    static {
        NEEDS.put("coal", new Need(1500, 1.0));
        NEEDS.put("iron", new Need(1200, 1.0));
        NEEDS.put("copper", new Need(600, 3.5));
        NEEDS.put("gold", new Need(300, 1.0));
        NEEDS.put("redstone", new Need(600, 4.5));
        NEEDS.put("lapis", new Need(400, 6.5));
        NEEDS.put("diamond", new Need(100, 1.0));
    }

    private OreEconomy() {}

    public static int blocksPerPlayer(String ore) {
        Need n = NEEDS.get(ore);
        return n == null ? 0 : n.blocksPerPlayer();
    }

    /** Thickest a vein may get (half height), so it stays a seam rather than a block of ore. */
    public static final int MAX_HALF_HEIGHT = 16;

    /** Volume of a vein's ellipsoid: length r, width 0.4 r, half height h. */
    public static double volume(int radius, int halfHeight) {
        return 4.0 / 3.0 * Math.PI * radius * (0.4 * radius) * halfHeight;
    }

    /** Natural half height for a radius: max(3, r / 6). */
    public static int halfHeight(int radius) {
        return Math.max(3, radius / 6);
    }

    /**
     * Half height for a vein: the natural one, or thicker when the radius is capped (small worlds) and the vein
     * would otherwise need a core density above {@link #MAX_CORE_DENSITY}. Small worlds get deeper seams, not
     * less ore.
     */
    public static int halfHeight(int radius, int oreBlocks) {
        int h = halfHeight(radius);
        while (h < MAX_HALF_HEIGHT && density(oreBlocks, radius, h) > MAX_CORE_DENSITY) h++;
        return h;
    }

    private static double density(int oreBlocks, int radius, int halfHeight) {
        return oreBlocks / (STONE_SHARE * PROFILE_MEAN * volume(radius, halfHeight));
    }

    /** Peak ore chance that gives oreBlocks in a vein of this radius (and its thickness), after caves. */
    public static double coreDensity(int oreBlocks, int radius) {
        return density(oreBlocks, radius, halfHeight(radius, oreBlocks));
    }

    /** Radius at which a vein of oreBlocks has the target core density, times the vein-size setting. */
    public static int radiusFor(int oreBlocks, double veinSize) {
        double k = STONE_SHARE * PROFILE_MEAN * TARGET_CORE_DENSITY * (4.0 / 3.0 * Math.PI * 0.4 / 6.0);
        return (int) Math.round(Math.cbrt(oreBlocks / k) * veinSize);
    }

    /**
     * Sizes one ore type for a world: vein count scales with players, the total ore is
     * players x blocks per player x ore amount, split evenly over the veins (so ore amount makes veins richer).
     */
    public static VeinSpec size(OreVeinType t, int players, double oreAmount, double veinSize, int regionSize) {
        int perHome = t.perHomeFor4() == 0 ? 0
                : Math.max(1, (int) Math.round(t.perHomeFor4() * players / (double) PlannerConfig.BASE_PLAYERS));
        int total = (int) Math.round(t.blocksPerPlayer() * (double) players * oreAmount);
        int maxRadius = (int) Math.min(128, 0.3 * regionSize);
        // In small regions a vein can't grow wide enough for its share, so it grows thicker; only if even the
        // thickest seam can't hold it do we add veins.
        while (perHome > 0 && perHome < 16 && coreDensity(total / Math.max(1, perHome * t.homes().size()), maxRadius) > MAX_CORE_DENSITY) {
            perHome++;
        }
        int veins = Math.max(1, perHome * t.homes().size());
        int perVein = Math.max(1, total / veins);
        // The vein-size setting can shrink a vein only until it would be packed solid at its natural thickness.
        int densest = 8;
        while (densest < 128 && density(perVein, densest, halfHeight(densest)) > MAX_CORE_DENSITY) densest++;
        int radius = Math.max(8, Math.min(maxRadius, Math.max(densest, radiusFor(perVein, veinSize))));
        return new VeinSpec(t.name(), t.homes(), perHome, radius, perVein);
    }

    public static List<VeinSpec> size(List<OreVeinType> types, int players, double oreAmount, double veinSize, int regionSize) {
        return types.stream().map(t -> size(t, players, oreAmount, veinSize, regionSize)).toList();
    }
}
