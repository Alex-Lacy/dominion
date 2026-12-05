package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * World-creation settings for the supercontinent planner. Defaults match the design audit.
 *
 * @param regionSizeBlocks     side of the square area each biome region gets, in blocks
 * @param landFractionOfBorder share of the world-border square that is land (the rest is the ocean ring)
 * @param regions              the biome regions, one each (islands sit offshore)
 * @param veins                ore vein types, their home biomes (with random ore homes, the pool), count and size
 * @param oreHomes             how veins pick their biomes; FIXED for worlds saved before the setting
 */
public record PlannerConfig(int regionSizeBlocks, double landFractionOfBorder, List<RegionSpec> regions, List<VeinSpec> veins, OreHomes oreHomes) {

    public PlannerConfig {
        if (regionSizeBlocks < 64) throw new IllegalArgumentException("region size must be at least 64 blocks");
        if (landFractionOfBorder < 0.1 || landFractionOfBorder > 0.9) throw new IllegalArgumentException("land fraction must be 0.1 to 0.9");
        if (regions.stream().filter(r -> r.kind() == RegionSpec.Kind.LAND).count() < 2) throw new IllegalArgumentException("need at least 2 land regions");
        regions = List.copyOf(regions);
        veins = List.copyOf(veins);
        if (oreHomes == null) oreHomes = OreHomes.FIXED;
    }

    /** Ordered (FIXED) ore homes, as worlds made before the setting. */
    public PlannerConfig(int regionSizeBlocks, double landFractionOfBorder, List<RegionSpec> regions, List<VeinSpec> veins) {
        this(regionSizeBlocks, landFractionOfBorder, regions, veins, OreHomes.FIXED);
    }

    /** Players the default preset is balanced for. */
    public static final int BASE_PLAYERS = 4;
    /** Region size for {@link #BASE_PLAYERS} players: a continent about 1,300 blocks across. */
    public static final int BASE_REGION_SIZE = 192;

    /** The 4-player world. */
    public static PlannerConfig defaults() {
        return forPlayers(BASE_PLAYERS, 1.0, 0.55, 1.0, 1.0, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    /** The old full-size layout (768-block regions), kept for tests of big worlds. */
    public static PlannerConfig large() {
        return defaults().withRegionSize(768);
    }

    /** Kept for older tests: same as {@link #defaults()}. */
    public static PlannerConfig test() {
        return defaults();
    }

    /**
     * Sizes a world for a group: land area and the number of ore veins grow in step with the player
     * count, so each player gets about the same land and ore whatever the group size.
     *
     * @param sizeScale  multiplies the width (1 = the standard amount of land per player)
     * @param oreAmount  multiplies the number of veins (1 = standard)
     * @param veinSize   multiplies each vein's radius (1 = standard)
     * @param veins      ore vein types; vein counts are written for {@link #BASE_PLAYERS} players
     */
    public static PlannerConfig forPlayers(int players, double sizeScale, double landFraction, double oreAmount, double veinSize,
                                           List<RegionSpec> regions, List<OreVeinType> veins) {
        return forPlayers(players, sizeScale, landFraction, oreAmount, veinSize, 1.0, OreEconomy.DEFAULT_UPRIGHT, regions, veins);
    }

    /**
     * @param veinCount multiplies the number of veins; the same ore is shared over them (below 1: fewer, bigger)
     * @param upright   vein shape, 0 = flat seams to 1 = upright ore bodies
     */
    public static PlannerConfig forPlayers(int players, double sizeScale, double landFraction, double oreAmount, double veinSize,
                                           double veinCount, double upright, List<RegionSpec> regions, List<OreVeinType> veins) {
        return forPlayers(players, sizeScale, landFraction, oreAmount, veinSize, veinCount, upright, OreHomes.FIXED, regions, veins);
    }

    /**
     * @param oreHomes how veins pick their biomes: each vein type's homes become its pool for this mode
     *                 ({@link OreHomes#pool}), so the saved world holds the pool written out
     */
    public static PlannerConfig forPlayers(int players, double sizeScale, double landFraction, double oreAmount, double veinSize,
                                           double veinCount, double upright, OreHomes oreHomes, List<RegionSpec> regions, List<OreVeinType> veins) {
        veins = veins.stream().map(v -> v.withHomes(oreHomes.pool(v, regions))).toList();
        int p = Math.max(1, players);
        int regionSize = Math.max(64, (int) Math.round(BASE_REGION_SIZE * Math.sqrt(p / (double) BASE_PLAYERS) * sizeScale));
        int land = (int) regions.stream().filter(r -> r.kind() == RegionSpec.Kind.LAND).count();
        int spacing = veinSpacing(land, regionSize, p);
        List<VeinSpec> sized = OreEconomy.size(veins, p, oreAmount, veinSize, veinCount, upright, regionSize).stream()
                .map(v -> v.withSpacing(spacing)).toList();
        return new PlannerConfig(regionSize, landFraction, regions, sized, oreHomes);
    }

    /**
     * Vein spacing: three claim cells, so no 3 x 3 start can hold two vein centres. The cell size is the claim
     * layout's estimate for this world (the survey of the finished continent nearly always agrees).
     */
    public static int veinSpacing(int landRegions, int regionSize, int players) {
        return 3 * io.github.alexlacy.dominion.core.ClaimLayout.estimate(Math.max(2, landRegions), regionSize, players).cellBlocks();
    }

    /** A fixed region size; vein spacing scales with it (cells grow with the regions for the same players). */
    public PlannerConfig withRegionSize(int blocks) {
        List<VeinSpec> v = veins.stream().map(x -> x.spacing() == 0 ? x
                : x.withSpacing((int) Math.round(x.spacing() * blocks / (double) regionSizeBlocks))).toList();
        return new PlannerConfig(blocks, landFractionOfBorder, regions, v, oreHomes);
    }

}
