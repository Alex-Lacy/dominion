package io.github.alexlacy.dominion.planner;

import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.Scarcity;
import java.util.List;

/**
 * Which home a place belongs to, for the scarcity rules: the planned surface biome there, or for rivers,
 * beaches and anything the preset doesn't list, the biome of the region it's in. Caves count as the region above.
 */
public final class HomeLocator {
    /** A place's home biome and climate band (lower case, as in the preset). */
    public record Place(String biome, String band) {}

    private final ContinentPlan plan;
    private final Economy economy;

    public HomeLocator(ContinentPlan plan, Economy economy) {
        this.plan = plan;
        this.economy = economy;
    }

    public Place at(double x, double z) {
        String biome = plan.biomeAt(x, z);
        Economy.Biome b = economy.biome(biome);
        if (b == null) {
            Region r = plan.regionAt(x, z);
            biome = r.biome();
            b = economy.biome(biome);
            if (b == null) return new Place(biome, r.band().name().toLowerCase());
        }
        return new Place(biome, b.band());
    }

    /** The home for a biome id the preset lists, or null (rivers, beaches: their ground takes the region's home). */
    public @org.jspecify.annotations.Nullable Place placeOf(String biome) {
        Economy.Biome b = economy.biome(biome);
        return b == null ? null : new Place(biome, b.band());
    }

    public boolean isHome(List<String> homes, double x, double z) {
        if (homes == null) return true;
        Place p = at(x, z);
        return Scarcity.isHome(homes, p.biome(), p.band());
    }
}
