package io.github.alexlacy.dominion.planner;

import java.util.List;

/** World-creation settings for the supercontinent planner. Defaults match the design audit. */
public record PlannerConfig(int regionSizeBlocks, double landFractionOfBorder, List<RegionSpec> regions, List<VeinSpec> veins) {

    public static PlannerConfig defaults() {
        return new PlannerConfig(768, 0.55, DefaultPreset.REGIONS, DefaultPreset.VEINS);
    }

    public PlannerConfig withRegionSize(int blocks) {
        return new PlannerConfig(blocks, landFractionOfBorder, regions, veins);
    }
}
