package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * An ore vein type as configured, before a world is sized: home biomes, veins per home region for a
 * 4-player world, and ore blocks per player for a season (see {@link OreEconomy}).
 */
public record OreVeinType(String name, List<String> homes, int perHomeFor4, int blocksPerPlayer) {}
