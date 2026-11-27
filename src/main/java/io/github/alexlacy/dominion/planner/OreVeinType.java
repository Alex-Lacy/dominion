package io.github.alexlacy.dominion.planner;

import java.util.List;

/**
 * An ore vein type as configured, before a world is sized: home biomes, veins in all for a 4-player world
 * (they scale with players), and ore blocks per player for a season (see {@link OreEconomy}).
 */
public record OreVeinType(String name, List<String> homes, int veinsFor4, int blocksPerPlayer) {}
