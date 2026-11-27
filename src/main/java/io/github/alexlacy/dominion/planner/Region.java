package io.github.alexlacy.dominion.planner;

/** A placed region: its biome, the centre of its area in block coordinates, and its ground shape. */
public record Region(int index, String biome, Band band, double x, double z, Terrain terrain) {}
