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
 * <li>gold 250: golden apples and carrots, powered rails, clocks (a little under need, since nether gold ore is open to all)
 * <li>redstone 300: contraptions, powered rails, compasses, clocks (it shares its vein with emerald, so less is enough)
 * <li>emerald 100: trading with villagers and claim prices; mined from the heart of the redstone vein
 * <li>lapis 400: enchanting (up to 3 per enchant) and claim prices
 * <li>diamond 100: one full set of tools and armour (35), enchanting table, jukeboxes, trades and claim prices
 * <li>tin 200 (only with a tin mod): tin chests, golems, a retrieval block and range cards, a lunch box, bronze
 * </ul>
 */
public final class OreEconomy {
    /** Each ore's preferred depth: a vein's middle sits within 8 blocks of it, unless moved (see OreVeinStructure). */
    public static final Map<String, Integer> VEIN_DEPTH = Map.of(
            "coal", 48, "copper", 32, "tin", 24, "iron", 16, "lapis", 0, "gold", -16, "redstone", -32, "diamond", -48);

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
        NEEDS.put("gold", new Need(250, 1.0));
        // Redstone ore drops 2 to 3 before Fortune.
        NEEDS.put("redstone", new Need(300, 2.5));
        NEEDS.put("emerald", new Need(100, 1.0));
        NEEDS.put("lapis", new Need(400, 6.5));
        NEEDS.put("diamond", new Need(100, 1.0));
        // Raw tin drops 1, like raw iron: 500 blocks a player.
        NEEDS.put("tin", new Need(200, 1.0));
    }

    private OreEconomy() {}

    /**
     * Ores mined from another ore's veins rather than their own: emerald comes in the redstone vein, densest at its
     * heart (see {@link #emeraldShare}). Still 7 vein types.
     */
    public static final Map<String, String> CARRIED_BY = Map.of("emerald", "redstone");

    /** Ore blocks per player a vein type holds: its own ore plus any ore it carries (redstone 300 + emerald 250). */
    public static int blocksPerPlayer(String ore) {
        if (CARRIED_BY.containsKey(ore)) return 0;
        Need n = NEEDS.get(ore);
        int out = n == null ? 0 : n.blocksPerPlayer();
        for (var e : CARRIED_BY.entrySet()) if (e.getValue().equals(ore)) out += NEEDS.get(e.getKey()).blocksPerPlayer();
        return out;
    }

    /** Share of a mixed vein's ore blocks that are emerald at its centre and at its rim. */
    public static final double EMERALD_HEART = 0.7, EMERALD_RIM = 0.2;
    /**
     * How fast the emerald share falls from heart to rim, as a power of the distance out (0 centre, 1 rim). 1.6 makes
     * the vein about 45% emerald overall (250 of 550 blocks per player), with ore densest at the spine.
     */
    public static final double EMERALD_FALLOFF = 1.6;

    /**
     * Chance that an ore block in the emerald and redstone vein is emerald.
     *
     * @param d the ellipsoid distance squared, 0 at the centre and 1 at the rim (as the ore chance uses)
     */
    public static double emeraldShare(double d) {
        double r = Math.sqrt(Math.max(0, Math.min(1, d)));
        return EMERALD_HEART - (EMERALD_HEART - EMERALD_RIM) * Math.pow(r, EMERALD_FALLOFF);
    }

    /** Width of a flat seam, as a share of its length radius. */
    public static final double FLAT_WIDTH = 0.4;
    /** The default vein shape: 1 = upright bodies of ore, taller than they are wide, for quarries. */
    public static final double DEFAULT_UPRIGHT = 1.0;

    /**
     * A vein's proportions for a shape setting from 0 (flat seams: wide and thin, the old shape) to 1 (upright:
     * about 1.6 times as tall as it is long, like a real ore body you dig a quarry into).
     *
     * @param width           width across, as a share of the length radius
     * @param heightPerRadius natural half height as a share of the length radius
     * @param maxHalfHeight   tallest a vein may get; placement may squash it further to keep it underground
     */
    public record Proportions(double width, double heightPerRadius, int maxHalfHeight) {
        public static Proportions of(double upright) {
            double u = Math.max(0, Math.min(1, upright));
            return new Proportions(FLAT_WIDTH + 0.3 * u, 1.0 / 6.0 + (1.6 - 1.0 / 6.0) * u, (int) Math.round(16 + 32 * u));
        }
    }

    /** Volume of a vein's ellipsoid: length radius r, width w r, half height h. */
    public static double volume(int radius, int halfHeight, double width) {
        return 4.0 / 3.0 * Math.PI * radius * (width * radius) * halfHeight;
    }

    /** Peak ore chance that puts oreBlocks in this ellipsoid, after caves. */
    public static double density(int oreBlocks, int radius, int halfHeight, double width) {
        return oreBlocks / (STONE_SHARE * PROFILE_MEAN * volume(radius, halfHeight, width));
    }

    public static double coreDensity(VeinSpec v) {
        return density(v.oreBlocks(), v.radius(), v.halfHeight(), v.width());
    }

    /** Half height of the flat seams worlds were made with before veins had a shape setting. */
    public static int legacyHalfHeight(int radius, int oreBlocks) {
        int h = Math.max(3, radius / 6);
        while (h < 16 && density(oreBlocks, radius, h, FLAT_WIDTH) > MAX_CORE_DENSITY) h++;
        return h;
    }

    /**
     * The everyday ores: everyone needs them all season, so their veins keep step with the players for longer
     * (coal 1.5 veins a player, iron 1, up to {@link #BASIC_STEP_PLAYERS} players). The rarer ores thin out sooner.
     */
    public static final java.util.Set<String> BASIC = java.util.Set.of("coal", "iron");

    /**
     * Coal and iron veins keep step with players up to this many; past it they grow with the square root too.
     * Tried at 12 and 16: the veins no longer fit three claim cells apart in their home biomes, and planning a
     * large world took minutes.
     */
    public static final int BASIC_STEP_PLAYERS = 8;

    /**
     * Vein count for this many players, as a multiple of the count for 4. Up to 4 players, in step with them.
     * Above 4, coal and iron stay in step up to {@link #BASIC_STEP_PLAYERS} players (8 get twice the veins of 4:
     * coal 12, iron 8), then grow with the square root (16 players: coal 17, iron 11), so a big group isn't
     * left with half its players owning no iron. Every other ore grows with the square root from 4 (twice as
     * many veins for 16 players), each vein bigger so the ore per player holds, and it stays something to
     * trade for.
     */
    public static double veinScale(String ore, int players) {
        double r = players / (double) PlannerConfig.BASE_PLAYERS;
        if (r <= 1) return r;
        if (!BASIC.contains(ore)) return Math.sqrt(r);
        double step = BASIC_STEP_PLAYERS / (double) PlannerConfig.BASE_PLAYERS;
        return r <= step ? r : step * Math.sqrt(r / step);
    }

    /**
     * Sizes one ore type for a world. Vein count = veins for 4 players x {@link #veinScale(String, int)} x the vein-count setting
     * (at least 1); total ore = players x blocks per player x ore amount, split evenly over the veins, so fewer
     * veins means bigger ones and ore amount makes veins richer. Each vein gets the size that puts its core at
     * the target density, times the vein-size setting; one that can't hold its share grows taller, then longer,
     * and only splits in two when even that isn't enough.
     */
    public static VeinSpec size(OreVeinType t, int players, double oreAmount, double veinSize, double veinCount, double upright, int regionSize) {
        int count = t.veinsFor4() == 0 ? 0
                : Math.max(1, (int) Math.round(t.veinsFor4() * veinScale(t.name(), players) * veinCount));
        int total = (int) Math.round(t.blocksPerPlayer() * (double) players * oreAmount);
        int maxRadius = (int) Math.max(8, Math.min(128, 0.3 * regionSize));
        Proportions pr = Proportions.of(upright);
        while (true) {
            int perVein = Math.max(1, total / Math.max(1, count));
            int r = Math.max(8, Math.min(maxRadius, radiusFor(perVein, veinSize, pr)));
            int h = Math.max(3, Math.min(pr.maxHalfHeight(), (int) Math.round(pr.heightPerRadius() * r)));
            while (density(perVein, r, h, pr.width()) > MAX_CORE_DENSITY && h < pr.maxHalfHeight()) h++;
            while (density(perVein, r, h, pr.width()) > MAX_CORE_DENSITY && r < maxRadius) r++;
            if (density(perVein, r, h, pr.width()) <= MAX_CORE_DENSITY || count == 0 || count >= 256) {
                return new VeinSpec(t.name(), t.homes(), count, r, h, pr.width(), perVein, 0);
            }
            count++;
        }
    }

    /** Length radius at which a vein of oreBlocks has the target core density, times the vein-size setting. */
    static int radiusFor(int oreBlocks, double veinSize, Proportions pr) {
        double v = oreBlocks / (STONE_SHARE * PROFILE_MEAN * TARGET_CORE_DENSITY);
        double r = Math.cbrt(v / (4.0 / 3.0 * Math.PI * pr.width() * pr.heightPerRadius()));
        if (pr.heightPerRadius() * r > pr.maxHalfHeight()) r = Math.sqrt(v / (4.0 / 3.0 * Math.PI * pr.width() * pr.maxHalfHeight()));
        return (int) Math.round(r * veinSize);
    }

    public static List<VeinSpec> size(List<OreVeinType> types, int players, double oreAmount, double veinSize, double veinCount,
                                      double upright, int regionSize) {
        return types.stream().map(t -> size(t, players, oreAmount, veinSize, veinCount, upright, regionSize)).toList();
    }
}
