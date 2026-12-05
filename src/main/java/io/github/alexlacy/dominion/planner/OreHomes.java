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
 * solver gets a new id and old ids keep the old one.
 */
public enum OreHomes {
    RANDOM("random1"), LISTED("listed1"), FIXED("fixed");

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

    /** Reads the saved form or a config word ("random", "listed", "fixed", with or without a version). */
    public static OreHomes parse(String s) {
        String t = s.trim().toLowerCase(Locale.ROOT);
        for (OreHomes m : values()) if (m.id.equals(t) || m.name().toLowerCase(Locale.ROOT).equals(t)) return m;
        throw new IllegalArgumentException("ore homes should be random, listed or fixed: " + s);
    }

    /** Short name for screens and config: Random, Listed, Fixed. */
    public String label() {
        return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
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
        if (this == RANDOM && ore.pool() == OreVeinType.Pool.BANDS) {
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
