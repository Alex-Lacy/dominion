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
            OUTPOST_SALT, new int[] {14, 4},  // pillager outposts (32, 8)
            14357617, new int[] {8, 2},     // desert pyramids (32, 8); they also need dry land at all four corners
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

    /** The ancient cities' structure set (26.3 data: random spread, spacing 24, separation 8). */
    public static final int ANCIENT_CITY_SALT = 20083232;

    /**
     * The guaranteed ancient city: if (chunkX, chunkZ) falls in the spread cell (spacing chunks a side) that holds
     * the plan's city site, that cell's attempt goes to the site's chunk, where the plan makes deep dark. Null for
     * other sets, other cells, and outside a Dominion world. Natural cities elsewhere are untouched.
     */
    public static net.minecraft.world.level.@org.jspecify.annotations.Nullable ChunkPos cityChunk(int salt, int chunkX, int chunkZ, int spacing) {
        if (salt != ANCIENT_CITY_SALT || spacing <= 0) return null;
        var plan = ActivePlan.get();
        int[] site = plan == null ? null : plan.ancientCity();
        if (site == null) return null;
        int sx = Math.floorDiv(site[0], 16), sz = Math.floorDiv(site[1], 16);
        if (Math.floorDiv(chunkX, spacing) != Math.floorDiv(sx, spacing) || Math.floorDiv(chunkZ, spacing) != Math.floorDiv(sz, spacing)) return null;
        return new net.minecraft.world.level.ChunkPos(sx, sz);
    }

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
        var plan = ActivePlan.get();
        if (plan == null) return null;
        if (salt == MANSION_SALT) return mansionSpacing(plan.config().regionSizeBlocks());
        return DENSER.get(salt);
    }

    static final int MANSION_SALT = 10387319;

    /**
     * Mansions (vanilla 80, 20) need one dark forest, which is one region here, so they are spaced about
     * one region apart: roughly one or two mansion chances per dark forest at any group size.
     */
    static int[] mansionSpacing(int regionSizeBlocks) {
        int spacing = Math.max(8, Math.min(24, (int) Math.round(regionSizeBlocks / 16.0 * 0.8)));
        return new int[] {spacing, Math.max(2, spacing / 4)};
    }
}
