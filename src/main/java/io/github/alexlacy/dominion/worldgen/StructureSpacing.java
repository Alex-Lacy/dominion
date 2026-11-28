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

    /** salt to {spacing, separation} in chunks. */
    static final Map<Integer, int[]> DENSER = Map.of(
            10387312, new int[] {18, 6},   // villages (vanilla 34, 8)
            10387319, new int[] {28, 8},   // woodland mansions (80, 20)
            165745296, new int[] {20, 6},  // pillager outposts (32, 8)
            14357617, new int[] {16, 5},   // desert pyramids (32, 8)
            14357618, new int[] {16, 5},   // igloos (32, 8)
            14357619, new int[] {16, 5},   // jungle temples (32, 8)
            14357620, new int[] {16, 5},   // swamp huts (32, 8)
            83469867, new int[] {20, 6});  // trail ruins (34, 8)

    /** The {spacing, separation} to use for a set with this salt, or null for vanilla's. */
    public static int[] forSalt(int salt) {
        return ActivePlan.get() == null ? null : DENSER.get(salt);
    }
}
