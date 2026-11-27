package io.github.alexlacy.dominion.planner;

/** One configured biome region. kind: LAND regions form the continent, ISLAND regions sit offshore. */
public record RegionSpec(String biome, Band band, Kind kind) {
    public enum Kind { LAND, ISLAND }
}
