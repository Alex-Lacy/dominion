package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * An ore vein type as placed in one world: home biomes, veins per home region, each vein's radius in
 * blocks, and how many ore blocks each vein holds (before caves take their share).
 */
public record VeinSpec(String name, List<String> homes, int perHome, int radius, int oreBlocks) {}
