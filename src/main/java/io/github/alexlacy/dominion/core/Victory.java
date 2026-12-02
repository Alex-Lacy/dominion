package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Victory point rules, pure Java so they are unit-tested. A player scores:
 * <ul>
 *   <li>1 per biome they hold at least {@link #BIOME_CELLS} cells of (a cell's biome is its main one);
 *   <li>{@link #LARGEST_VP} for the Largest Territory (at least {@link #LARGEST_MIN} cells; like Catan's
 *       longest road, the holder keeps it on a tie and loses it only when someone has strictly more);
 *   <li>1 per Dominion achievement and 1 per listed hard vanilla advancement;
 *   <li>{@link #ALL_VANILLA_VP} more for every vanilla advancement.
 * </ul>
 */
public final class Victory {
    private Victory() {}

    public static final int BIOME_CELLS = 2;
    public static final int LARGEST_VP = 2;
    public static final int LARGEST_MIN = 10;
    public static final int ALL_VANILLA_VP = 2;
    /** Cells to hold for the "Dominion" achievement. Players get about 100 cells' worth of land each at any group size. */
    public static final int DOMINION_CELLS = 50;

    /** A Dominion achievement: id (also its advancement, dominion:&lt;id&gt;), title and what it asks. */
    public record Achievement(String id, String title, String description) {}

    public static final List<Achievement> ACHIEVEMENTS = List.of(
            new Achievement("trophy_hunter", "Trophy Hunter", "Kill every biome token mob this world has"),
            new Achievement("far_holdings", "Far Holdings", "Found an outpost with an Outpost Stone"),
            new Achievement("foreign_goods", "Foreign Goods", "Pay for a claim with goods from a biome you don't hold"),
            new Achievement("surveyor", "Surveyor", "Set foot in every region of the continent"),
            new Achievement("dominion", "Dominion", "Hold " + DOMINION_CELLS + " cells of land"));

    /** Hard vanilla advancements worth 1 VP each: id and title. */
    public static final List<String[]> HARD_VANILLA = List.of(
            new String[] {"minecraft:husbandry/bred_all_animals", "Two by Two"},
            new String[] {"minecraft:husbandry/balanced_diet", "A Balanced Diet"},
            new String[] {"minecraft:adventure/kill_all_mobs", "Monsters Hunted"},
            new String[] {"minecraft:husbandry/obtain_netherite_hoe", "Serious Dedication"},
            new String[] {"minecraft:nether/all_effects", "How Did We Get Here?"},
            new String[] {"minecraft:nether/netherite_armor", "Cover Me in Debris"});

    /** One player's score, with its parts for /claim score. */
    public record Score(int biomes, boolean largest, int achievements, int hardVanilla, boolean allVanilla, int offerings) {
        /** Without offerings. */
        public Score(int biomes, boolean largest, int achievements, int hardVanilla, boolean allVanilla) {
            this(biomes, largest, achievements, hardVanilla, allVanilla, 0);
        }

        public int total() {
            return biomes + (largest ? LARGEST_VP : 0) + achievements + hardVanilla + (allVanilla ? ALL_VANILLA_VP : 0) + offerings;
        }
    }

    /** Biome points: biomes with at least BIOME_CELLS cells, given cells per main biome. */
    public static int biomePoints(Map<String, Integer> cellsByBiome) {
        int n = 0;
        for (int c : cellsByBiome.values()) if (c >= BIOME_CELLS) n++;
        return n;
    }

    /** Biomes that score, sorted, for the breakdown. */
    public static List<String> scoringBiomes(Map<String, Integer> cellsByBiome) {
        List<String> out = new ArrayList<>();
        cellsByBiome.forEach((b, c) -> { if (c >= BIOME_CELLS) out.add(b); });
        out.sort(null);
        return out;
    }

    /**
     * Who holds the Largest Territory now, given each player's cell count and the current holder (or null).
     * The holder keeps it unless someone has strictly more; a new holder must be the only one with the most.
     */
    public static UUID largest(Map<UUID, Integer> cells, UUID holder) {
        int max = 0;
        for (int c : cells.values()) max = Math.max(max, c);
        if (max < LARGEST_MIN) return null;
        if (holder != null && cells.getOrDefault(holder, 0) >= max) return holder;
        UUID top = null;
        for (var e : cells.entrySet()) {
            if (e.getValue() == max) {
                if (top != null) return null;
                top = e.getKey();
            }
        }
        return top;
    }

    /** Has a player killed every token mob that this world has? Tokens is the world's set; an empty set can't be completed. */
    public static boolean trophyHunterDone(Collection<String> killed, Collection<String> worldTokens) {
        return !worldTokens.isEmpty() && killed.containsAll(worldTokens);
    }
}
