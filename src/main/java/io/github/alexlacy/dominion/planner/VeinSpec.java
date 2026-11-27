package io.github.alexlacy.dominion.planner;

import java.util.List;

/** An ore vein type: its home biomes and how many veins each home region gets. */
public record VeinSpec(String name, List<String> homes, int perHome, int radius) {}
