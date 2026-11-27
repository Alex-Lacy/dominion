package io.github.alexlacy.dominion.planner;

/** One biome region in a preset: its biome, climate band, whether it's an offshore island, and its ground shape. */
public record RegionSpec(String biome, Band band, Kind kind, Terrain terrain) {
    public enum Kind { LAND, ISLAND }

    public RegionSpec(String biome, Band band, Kind kind) {
        this(biome, band, kind, Terrain.forBiome(biome));
    }
}
