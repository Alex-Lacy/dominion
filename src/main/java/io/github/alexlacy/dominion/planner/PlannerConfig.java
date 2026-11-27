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

    public static PlannerConfig defaults() {
        return new PlannerConfig(768, 0.55, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    /** Same biomes and veins at a quarter of the width: about 1,200 blocks across, quick to explore. */
    public static PlannerConfig test() {
        return defaults().withRegionSize(192).withVeinSizeScale(0.5);
    }

    public PlannerConfig withRegionSize(int blocks) {
        return new PlannerConfig(blocks, landFractionOfBorder, regions, veins);
    }

    public PlannerConfig withVeinSizeScale(double scale) {
        return new PlannerConfig(regionSizeBlocks, landFractionOfBorder, regions,
                veins.stream().map(v -> new VeinSpec(v.name(), v.homes(), v.perHome(), Math.max(8, (int) Math.round(v.radius() * scale)))).toList());
    }
}
