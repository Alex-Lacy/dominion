package io.github.alexlacy.dominion.planner;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * How a world picks the biomes its ore veins go to (the "Ore homes" world setting).
 * <ul>
 * <li>RANDOM: each ore's pool (by default every land biome in the climate bands its listed homes cover), and
 *     every vein picks its biome and spot together, as far from the veins so far as it can. Different biomes
 *     every world.</li>
 * <li>LISTED: the same solver, but each ore stays on its preset list.</li>
 * <li>FIXED: the ordered placement of earlier versions: vein 1 to the first biome on the list, vein 2 to the
 *     second, and so on. Worlds saved before this setting existed are FIXED, so their veins never move.</li>
 * </ul>
 * The saved form carries a version number: changing the solver later would move veins in saved worlds, so a new
 * solver gets a new id and old ids keep the old one. Version 2 (random2, listed2) breaks a tie between sites
 * toward a thin biome (fewer than 3 resources); worlds saved as random1 or listed1 keep the version 1 solver.
 */
public enum OreHomes {
    RANDOM("random2"), LISTED("listed2"), FIXED("fixed"), RANDOM_V1("random1"), LISTED_V1("listed1");

    /** The modes a new world can pick, in the order the world screen cycles through them. */
    public static final List<OreHomes> CHOICES = List.of(RANDOM, LISTED, FIXED);

    private final String id;

    OreHomes(String id) {
        this.id = id;
    }

    /** The saved form, with its version. */
    public String id() {
        return id;
    }

    /** True if veins pick their biome and spot together (RANDOM and LISTED). */
    public boolean solver() {
        return this != FIXED;
    }

    /** True if a tie between vein sites goes to a thin biome (version 2 of the solver). */
    public boolean thinTiebreak() {
        return this == RANDOM || this == LISTED;
    }

    /** The mode a world screen shows next after this one. */
    public OreHomes next() {
        int i = CHOICES.indexOf(this);
        return CHOICES.get(i < 0 ? 0 : (i + 1) % CHOICES.size());
    }

    /** Reads the saved form or a config word ("random", "listed", "fixed", with or without a version). */
    public static OreHomes parse(String s) {
        String t = s.trim().toLowerCase(Locale.ROOT);
        for (OreHomes m : values()) if (m.id.equals(t)) return m;
        for (OreHomes m : CHOICES) if (m.name().toLowerCase(Locale.ROOT).equals(t)) return m;
        throw new IllegalArgumentException("ore homes should be random, listed or fixed: " + s);
    }

    /** Short name for screens and config: Random, Listed, Fixed. */
    public String label() {
        String n = name().replace("_V1", "");
        return n.charAt(0) + n.substring(1).toLowerCase(Locale.ROOT);
    }

    /**
     * The biomes an ore may go to in this mode. FIXED keeps the list as it is (order matters). LISTED keeps the
     * listed biomes less any denied. RANDOM with pool "bands" adds every land biome in a band the list covers;
     * with pool "list" it is the list. Denied biomes are never in the pool.
     */
    public List<String> pool(OreVeinType ore, List<RegionSpec> regions) {
        if (this == FIXED) return ore.homes();
        List<String> out = new ArrayList<>();
        for (String h : ore.homes()) if (!ore.deny().contains(h) && !out.contains(h)) out.add(h);
        if ((this == RANDOM || this == RANDOM_V1) && ore.pool() == OreVeinType.Pool.BANDS) {
            Set<Band> bands = EnumSet.noneOf(Band.class);
            for (RegionSpec r : regions) if (ore.homes().contains(r.biome())) bands.add(r.band());
            for (RegionSpec r : regions) {
                if (r.kind() == RegionSpec.Kind.LAND && bands.contains(r.band()) && !ore.deny().contains(r.biome()) && !out.contains(r.biome())) {
                    out.add(r.biome());
                }
            }
        }
        return out;
    }
}
