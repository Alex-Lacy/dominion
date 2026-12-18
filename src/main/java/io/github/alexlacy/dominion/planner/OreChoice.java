package io.github.alexlacy.dominion.planner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Which ore vein types a new world gets: the configured list, plus tin when a tin mod is installed, less any ore
 * switched off on the world-creation screen. An ore that's off gets no veins, and its goods leave every tribute
 * (see Claims.worldEconomy). Chosen once, when the world is made: the world saves its vein list.
 */
public final class OreChoice {
    private OreChoice() {}

    /** Every ore a player can switch off, in the order the screen lists them (redstone carries emerald). */
    public static final List<String> ORES = List.of("coal", "iron", "copper", "gold", "redstone", "lapis", "diamond", "tin");

    /** Ores with no other natural source: the screen warns when they're off. */
    public static final Set<String> NO_OTHER_SOURCE = Set.of("coal", "iron");

    /**
     * @param base       the configured vein types
     * @param tinPresent whether a tin mod is installed (a block tagged c:ores/tin)
     * @param off        ores switched off
     */
    public static List<OreVeinType> select(List<OreVeinType> base, boolean tinPresent, Collection<String> off) {
        List<OreVeinType> out = new ArrayList<>();
        boolean hasTin = false;
        for (OreVeinType v : base) {
            if (v.name().equals("tin")) {
                hasTin = true;
                if (!tinPresent) continue;
            }
            if (!off.contains(v.name())) out.add(v);
        }
        if (tinPresent && !hasTin && !off.contains("tin")) out.add(DefaultPreset.TIN);
        return List.copyOf(out);
    }
}
