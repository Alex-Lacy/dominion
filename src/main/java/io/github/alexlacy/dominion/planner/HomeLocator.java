package io.github.alexlacy.dominion.planner;

import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.Scarcity;
import java.util.List;

/**
 * Which home a place belongs to, for the scarcity rules: the planned surface biome there, or for rivers,
 * beaches and anything the preset doesn't list, the biome of the region it's in. Caves count as the region above,
 * and also as themselves where a home names the cave (see isHome with the block's own biome).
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

    /**
     * An item's homes in this world, for drops, loot and trades. For an ore item (raw iron, iron ingots, nuggets,
     * blocks...) only the biomes where this world actually placed a vein of its ore count, not every biome on the
     * ore's list: a world with fewer veins than the list is long would otherwise let iron golems drop iron, and
     * villagers sell it, in biomes with no iron. Other items keep the preset's homes. Null if the item is open, and for
     * emerald, the villagers' currency, which drops and trades everywhere though tributes treat it as an ore good.
     */
    public @org.jspecify.annotations.Nullable List<String> homesHere(String item, Scarcity scarcity) {
        if (Scarcity.openLoot(item)) return null;
        List<String> homes = scarcity.itemHomes(item);
        if (homes == null || !scarcity.isOre(item)) return homes;
        List<String> names = plan.config().veins().stream().map(VeinSpec::name).toList();
        String vein = scarcity.veinOf(item, names);
        for (VeinSpec v : plan.config().veins()) {
            if (!v.name().equals(vein)) continue;
            List<String> placed = new java.util.ArrayList<>();
            for (String b : plan.veinBiomes(v.name())) placed.add(b.contains(":") ? b : "minecraft:" + b);
            return placed;
        }
        return homes;
    }

    /** As isHome, but a block whose own biome is a cave named in the homes is at home too. */
    public boolean isHome(List<String> homes, double x, double z, @org.jspecify.annotations.Nullable String ownBiome) {
        return Scarcity.caveHome(homes, ownBiome) || isHome(homes, x, z);
    }

    public boolean isHome(List<String> homes, double x, double z) {
        if (homes == null) return true;
        Place p = at(x, z);
        return Scarcity.isHome(homes, p.biome(), p.band());
    }
}
