package io.github.alexlacy.dominion.core;

import java.util.Locale;

/**
 * Map colours for biomes, so the claims map reads like a map: deserts sandy, forests green, peaks grey.
 * Matched on words in the biome's id (any namespace), first match wins, so modded biomes get a sensible colour too.
 */
public final class BiomeColours {
    private BiomeColours() {}

    /** Word in the id, and its colour. Order matters: "snowy_taiga" is snow, "dark_forest" is dark before forest. */
    private static final String[][] RULES = {
            {"deep_dark", "26313a"}, {"mushroom", "9a6fa8"}, {"cherry", "e7a3c8"}, {"pale_garden", "b9bfae"},
            {"frozen_ocean", "a9c6e8"}, {"ocean", "2e5d9e"}, {"river", "4f8fd6"}, {"beach", "e3d7a1"}, {"shore", "8d8d86"},
            {"ice", "cfe7f2"}, {"frozen", "dbeaf2"}, {"snowy", "eef3f6"}, {"grove", "cfdde0"},
            {"peaks", "a7a9ad"}, {"stony", "8e9095"}, {"windswept", "7f9483"}, {"slopes", "c6d1d6"},
            {"badlands", "c4663a"}, {"mesa", "c4663a"}, {"desert", "dfcf86"}, {"savanna", "b4ad55"},
            {"bamboo", "6fae3a"}, {"jungle", "3d9a2a"}, {"mangrove", "4f6b3a"}, {"swamp", "5c6e4a"},
            {"dark_forest", "2f5a26"}, {"birch", "86b35f"}, {"taiga", "3f6e5a"}, {"forest", "4c8a35"},
            {"meadow", "9ccf6a"}, {"sunflower", "a9cf52"}, {"plains", "8dbb55"}, {"wooded", "4c8a35"},
    };

    /** The colour (0xRRGGBB) for a biome id such as "minecraft:dark_forest"; a plain grass green for anything unknown. */
    public static int rgb(String biomeId) {
        String id = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        int colon = id.indexOf(':');
        if (colon >= 0) id = id.substring(colon + 1);
        for (String[] r : RULES) if (id.contains(r[0])) return Integer.parseInt(r[1], 16);
        return 0x7fa650;
    }
}
