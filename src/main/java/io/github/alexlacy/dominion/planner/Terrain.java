package io.github.alexlacy.dominion.planner;

import java.util.Locale;
import java.util.Map;

/**
 * How a region's ground is shaped. Each kind sets a target for vanilla's two big terrain inputs:
 * "continents" (how far inland, which lifts the ground) and "erosion" (low = mountainous, high = flat).
 */
public enum Terrain {
    WETLAND(-0.05, 0.8),
    FLAT(0.08, 0.55),
    ROLLING(0.18, 0.15),
    HILLS(0.3, -0.2),
    PLATEAU(0.35, -0.35),
    MOUNTAINS(0.5, -0.6),
    PEAKS(0.75, -0.9);

    public final double continents;
    public final double erosion;

    Terrain(double continents, double erosion) {
        this.continents = continents;
        this.erosion = erosion;
    }

    private static final Map<String, Terrain> DEFAULTS = Map.ofEntries(
            Map.entry("minecraft:swamp", WETLAND), Map.entry("minecraft:mangrove_swamp", WETLAND),
            Map.entry("minecraft:plains", FLAT), Map.entry("minecraft:sunflower_plains", FLAT), Map.entry("minecraft:snowy_plains", FLAT),
            Map.entry("minecraft:ice_spikes", FLAT), Map.entry("minecraft:desert", FLAT), Map.entry("minecraft:savanna", FLAT),
            Map.entry("minecraft:mushroom_fields", FLAT),
            Map.entry("minecraft:windswept_hills", HILLS), Map.entry("minecraft:windswept_gravelly_hills", HILLS),
            Map.entry("minecraft:windswept_forest", HILLS), Map.entry("minecraft:windswept_savanna", HILLS),
            Map.entry("minecraft:badlands", PLATEAU), Map.entry("minecraft:eroded_badlands", PLATEAU),
            Map.entry("minecraft:wooded_badlands", PLATEAU), Map.entry("minecraft:savanna_plateau", PLATEAU),
            Map.entry("minecraft:meadow", MOUNTAINS), Map.entry("minecraft:cherry_grove", MOUNTAINS), Map.entry("minecraft:grove", MOUNTAINS),
            Map.entry("minecraft:snowy_slopes", MOUNTAINS),
            Map.entry("minecraft:jagged_peaks", PEAKS), Map.entry("minecraft:frozen_peaks", PEAKS), Map.entry("minecraft:stony_peaks", PEAKS));

    /** The usual shape for a biome; forests, taigas, jungles and unknown biomes are rolling. */
    public static Terrain forBiome(String biome) {
        return DEFAULTS.getOrDefault(biome, ROLLING);
    }

    public static Terrain parse(String word) {
        return valueOf(word.toUpperCase(Locale.ROOT));
    }
}
