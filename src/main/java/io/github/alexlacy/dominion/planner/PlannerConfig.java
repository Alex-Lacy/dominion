package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * World-creation settings for the supercontinent planner. Defaults match the design audit.
 *
 * @param regionSizeBlocks     side of the square area each biome region gets, in blocks
 * @param landFractionOfBorder share of the world-border square that is land (the rest is the ocean ring)
 * @param regions              the biome regions, one each (islands sit offshore)
 * @param veins                ore vein types, their home biomes, count per home region and size
 */
public record PlannerConfig(int regionSizeBlocks, double landFractionOfBorder, List<RegionSpec> regions, List<VeinSpec> veins) {

    public PlannerConfig {
        if (regionSizeBlocks < 64) throw new IllegalArgumentException("region size must be at least 64 blocks");
        if (landFractionOfBorder < 0.1 || landFractionOfBorder > 0.9) throw new IllegalArgumentException("land fraction must be 0.1 to 0.9");
        if (regions.stream().filter(r -> r.kind() == RegionSpec.Kind.LAND).count() < 2) throw new IllegalArgumentException("need at least 2 land regions");
        regions = List.copyOf(regions);
        veins = List.copyOf(veins);
    }

    /** Players the default preset is balanced for. */
    public static final int BASE_PLAYERS = 4;
    /** Region size for {@link #BASE_PLAYERS} players: a continent about 1,300 blocks across. */
    public static final int BASE_REGION_SIZE = 192;

    /** Vein radius cap before the vein-size setting, so a vein holds about the same ore whatever the group size. */
    public static final int MAX_BASE_VEIN_RADIUS = (int) (0.3 * BASE_REGION_SIZE);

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
     * @param veins      vein counts as written for {@link #BASE_PLAYERS} players
     */
    public static PlannerConfig forPlayers(int players, double sizeScale, double landFraction, double oreAmount, double veinSize,
                                           List<RegionSpec> regions, List<VeinSpec> veins) {
        int p = Math.max(1, players);
        int regionSize = Math.max(64, (int) Math.round(BASE_REGION_SIZE * Math.sqrt(p / (double) BASE_PLAYERS) * sizeScale));
        double countScale = oreAmount * p / BASE_PLAYERS;
        List<VeinSpec> scaled = veins.stream().map(v -> new VeinSpec(v.name(), v.homes(),
                v.perHome() == 0 ? 0 : Math.max(1, (int) Math.round(v.perHome() * countScale)),
                Math.max(8, (int) Math.round(Math.min(Math.min(v.radius(), MAX_BASE_VEIN_RADIUS) * veinSize, 0.3 * regionSize))))).toList();
        return new PlannerConfig(regionSize, landFraction, regions, scaled);
    }

    public PlannerConfig withRegionSize(int blocks) {
        return new PlannerConfig(blocks, landFractionOfBorder, regions, veins);
    }

    public PlannerConfig withVeinSizeScale(double scale) {
        return new PlannerConfig(regionSizeBlocks, landFractionOfBorder, regions,
                veins.stream().map(v -> new VeinSpec(v.name(), v.homes(), v.perHome(), Math.max(8, (int) Math.round(v.radius() * scale)))).toList());
    }
}
