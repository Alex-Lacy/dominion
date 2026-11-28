package io.github.alexlacy.dominion.worldgen;

import java.util.Map;

/**
 * Denser spacing for vanilla structures whose biomes are one region each on a Dominion continent. Vanilla
 * spaces villages 34 chunks apart and mansions 80, which suits endless biomes; with one dark forest about
 * 250 blocks across, most worlds would have no mansion, and some village types none at all. Keyed by each
 * structure set's salt (from the 26.3 data), applied only while a Dominion world is loaded.
 */
public final class StructureSpacing {
    private StructureSpacing() {}

    static final int OUTPOST_SALT = 165745296;

    /** salt to {spacing, separation} in chunks. */
    static final Map<Integer, int[]> DENSER = Map.of(
            10387312, new int[] {12, 4},   // villages (vanilla 34, 8): about one per village-biome region
            10387319, new int[] {24, 6},   // woodland mansions (80, 20)
            OUTPOST_SALT, new int[] {14, 4},  // pillager outposts (32, 8)
            14357617, new int[] {12, 4},   // desert pyramids (32, 8)
            14357618, new int[] {12, 4},   // igloos (32, 8)
            14357619, new int[] {12, 4},   // jungle temples (32, 8)
            14357620, new int[] {12, 4},   // swamp huts (32, 8)
            83469867, new int[] {16, 5});  // trail ruins (34, 8)

    /** Buried treasure is a 1% chance per beach chunk in vanilla; Dominion coasts are short, so 5%. */
    public static final float BURIED_TREASURE_FREQUENCY = 0.05f;

    /** Pillager outposts pass in 20% of 16-chunk regions in vanilla; with fewer outpost biomes, 50%. */
    public static final float OUTPOST_FREQUENCY = 0.5f;

    /**
     * Vanilla keeps outposts 10 chunks from any village placement chunk. With villages every 12 chunks that
     * rules out every chunk, so in a Dominion world outposts keep 4 chunks (64 blocks) instead.
     */
    public static final int OUTPOST_VILLAGE_GAP = 4;

    /** Frequency to use for a set (salt, vanilla frequency), or the vanilla one. Buried treasure is salt 0 at 0.01. */
    public static float frequency(int salt, float vanilla) {
        if (ActivePlan.get() == null) return vanilla;
        if (salt == 0 && vanilla == 0.01f) return BURIED_TREASURE_FREQUENCY;
        if (salt == OUTPOST_SALT) return Math.max(vanilla, OUTPOST_FREQUENCY);
        return vanilla;
    }

    /** Exclusion-zone range in chunks to use for a set, or the vanilla one. */
    public static int exclusionRange(int salt, int vanilla) {
        return ActivePlan.get() != null && salt == OUTPOST_SALT ? Math.min(vanilla, OUTPOST_VILLAGE_GAP) : vanilla;
    }

    /** The {spacing, separation} to use for a set with this salt, or null for vanilla's. */
    public static int[] forSalt(int salt) {
        return ActivePlan.get() == null ? null : DENSER.get(salt);
    }
}
