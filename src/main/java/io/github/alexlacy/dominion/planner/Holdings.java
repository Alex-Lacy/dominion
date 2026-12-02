package io.github.alexlacy.dominion.planner;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.Scarcity;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a set of claim cells lets its owner make: the biomes and climate bands the cells lie in, and the ores
 * whose veins reach into them. Trade needs a difference, so the claim price uses this to ask only for goods
 * the buyer can't make on their own land and that someone else can. Pure Java.
 */
public final class Holdings {
    /** A biome counts as part of a cell when it covers at least this share of the cell's land. */
    public static final double MIN_BIOME_SHARE = 0.125;

    private final Set<String> biomes = new TreeSet<>(), bands = new TreeSet<>(), ores = new TreeSet<>();
    private final Set<String> veinTypes = new TreeSet<>();

    private Holdings() {}

    public static Holdings of(Collection<CellPos> cells, ClaimSurvey survey, Economy economy) {
        ContinentPlan plan = survey.plan();
        HomeLocator loc = new HomeLocator(plan, economy);
        Holdings h = new Holdings();
        int cb = survey.layout().cellBlocks();
        for (VeinSpec v : plan.config().veins()) h.veinTypes.add(v.name());
        for (CellPos c : cells) {
            double x0 = (double) c.x() * cb, z0 = (double) c.z() * cb;
            ClaimSurvey.CellInfo info = survey.cell(c);
            if (info.landShare() > 0) {
                h.add(loc.at(x0 + cb / 2.0, z0 + cb / 2.0));
                int total = info.biomes().values().stream().mapToInt(Integer::intValue).sum();
                for (Map.Entry<String, Integer> e : info.biomes().entrySet()) {
                    if (e.getValue() >= MIN_BIOME_SHARE * total) h.add(loc.placeOf(e.getKey()));
                }
            } else {
                // Open water: the sea's own biome (warm ocean for sea pickles), which the land survey doesn't count.
                h.add(loc.placeOf(plan.biomeAt(x0 + cb / 2.0, z0 + cb / 2.0)));
            }
            for (VeinSpec v : plan.config().veins()) {
                if (!h.ores.contains(v.name()) && reaches(plan, v, x0, z0, x0 + cb, z0 + cb)) h.ores.add(v.name());
            }
        }
        return h;
    }

    private void add(HomeLocator.Place p) {
        if (p == null) return;
        biomes.add(p.biome());
        bands.add(p.band());
    }

    /** Does a vein of this type (centre and radius from the plan) reach into the block box? */
    static boolean reaches(ContinentPlan plan, VeinSpec v, double x0, double z0, double x1, double z1) {
        Set<Long> chunks = plan.veinChunks().get(v.name());
        if (chunks == null) return false;
        for (long c : chunks) {
            double cx = ContinentPlan.unpackX(c) * 16 + 8, cz = ContinentPlan.unpackZ(c) * 16 + 8;
            double dx = Math.max(0, Math.max(x0 - cx, cx - x1)), dz = Math.max(0, Math.max(z0 - cz, cz - z1));
            if (dx * dx + dz * dz <= (double) v.radius() * v.radius()) return true;
        }
        return false;
    }

    public Set<String> biomes() {
        return java.util.Collections.unmodifiableSet(biomes);
    }

    public Set<String> bands() {
        return java.util.Collections.unmodifiableSet(bands);
    }

    /** Vein types (coal, iron, ...) that reach into these cells. */
    public Set<String> ores() {
        return java.util.Collections.unmodifiableSet(ores);
    }

    /** True if one of the homes is a biome or band of these cells. Null homes (open to all) are always home. */
    public boolean atHome(List<String> homes) {
        if (homes == null) return true;
        for (String h : homes) {
            if (biomes.contains(h)) return true;
            if (h.startsWith("band:") && bands.contains(h.substring(5))) return true;
        }
        return false;
    }

    /**
     * Can the owner make this item on this land, for good? Ore items need a vein of their ore here (the vein
     * type whose name is in the item's: "iron" for raw_iron and iron_block), not just the right biome.
     * Everything else follows the scarcity preset's homes; an item with no homes can be made by anyone.
     */
    public boolean makes(String item, Scarcity scarcity) {
        if (scarcity.isOre(item)) {
            String path = item.substring(item.indexOf(':') + 1);
            boolean known = false;
            for (String v : veinTypes) {
                if (!path.contains(v)) continue;
                known = true;
                if (ores.contains(v)) return true;
            }
            if (known) return false;
        }
        return atHome(scarcity.makeHomes(item));
    }
}
