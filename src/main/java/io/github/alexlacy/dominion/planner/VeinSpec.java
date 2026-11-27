package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * An ore vein type as placed in one world: home biomes, how many veins in all (shared out over the home
 * regions; when there are fewer veins than homes, some homes have none), and each vein's shape: radius along
 * its length, half height, width as a share of the radius, and the ore blocks it holds (before caves).
 */
public record VeinSpec(String name, List<String> homes, int count, int radius, int halfHeight, double width, int oreBlocks) {
    public VeinSpec {
        homes = List.copyOf(homes);
    }
}
