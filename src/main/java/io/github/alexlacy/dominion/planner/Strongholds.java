package io.github.alexlacy.dominion.planner;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a Dominion world's strongholds go. Vanilla rings start about 1,300 blocks out, which puts every
 * stronghold under the sea around a Dominion continent, out of reach. Instead the planner puts one per
 * eight players (at least one) under solid, low ground on the continent, as far as possible from every
 * region centre (where players tend to found) and from each other, then away from ore veins and in thin land, so
 * owning the way to the End lifts poor land rather than rich. The ground over each one is ordinary land:
 * unclaimed it's wilderness like any other, and whoever claims it may dig down to the End. Pure Java.
 */
public final class Strongholds {
    private Strongholds() {}

    /** Ground within this many blocks of a site must be solid land (no sea, river or beach), at the strictest. */
    public static final int GROUND_RADIUS = 64;
    /** Blocks round a site that no ore vein may reach, at the strictest (about a claim cell). */
    static final int VEIN_CLEAR = 48;
    /** Score taken off a site an ore vein reaches, and added for thin land, in region widths. */
    static final double VEIN_PENALTY = 0.5, THIN_BONUS = 0.25;
    private static final int STEP = 32;

    public record Site(int x, int z) {
        public int chunkX() { return Math.floorDiv(x, 16); }
        public int chunkZ() { return Math.floorDiv(z, 16); }
        public double distance(double ox, double oz) { return Math.hypot(x - ox, z - oz); }
    }

    public static int count(int players) {
        return 1 + Math.max(0, players - 1) / 8;
    }

    private static final java.util.Map<ContinentPlan, java.util.Map<Integer, List<Site>>> CACHE = new java.util.WeakHashMap<>();

    /** The sites for a planned world (cached per plan). */
    public static List<Site> sites(ContinentPlan plan, int players) {
        synchronized (CACHE) {
            return CACHE.computeIfAbsent(plan, k -> new java.util.HashMap<>()).computeIfAbsent(players, k -> List.copyOf(compute(plan, k)));
        }
    }

    private static List<Site> compute(ContinentPlan plan, int players) {
        int n = count(players);
        double r = plan.continentRadius();
        int span = (int) Math.ceil(r / STEP) * STEP;
        List<Site> chosen = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            Site best = null;
            for (int strict = 3; strict >= 0 && best == null; strict--) {
                best = pick(plan, chosen, span, r, strict);
            }
            if (best == null) break;
            chosen.add(best);
        }
        return chosen;
    }

    private static Site pick(ContinentPlan plan, List<Site> chosen, int span, double r, int strict) {
            Site best = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int x = -span; x <= span; x += STEP) {
                for (int z = -span; z <= span; z += STEP) {
                    if (Math.hypot(x, z) > 0.75 * r || !solidGround(plan, x, z, strict)) continue; // the mainland, not islands
                    // strict 3: also kept apart like veins, three claim cells from every vein, the ancient city and
                    // the other strongholds. Without room for that, the lower levels score veins as a penalty instead.
                    if (strict >= 3 && !spaced(plan, chosen, x, z)) continue;
                    double fromCentres = Double.MAX_VALUE;
                    for (Region g : plan.regions()) fromCentres = Math.min(fromCentres, Math.hypot(x - g.x(), z - g.z()));
                    // Never on top of a founding spot, whatever the preferences below.
                    if (strict >= 1 && plan.nearRegionCentre(x, z)) continue;
                    double fromOthers = Double.MAX_VALUE;
                    for (Site s : chosen) fromOthers = Math.min(fromOthers, s.distance(x, z));
                    // Far from founding spots; spread out; and fairly central so it's a shared place. Then, after those,
                    // away from ore veins and in thin land: owning the End's entrance should lift poor land, not rich.
                    double score = fromCentres + 0.5 * Math.min(fromOthers, r) - 0.15 * Math.hypot(x, z);
                    double region = plan.config().regionSizeBlocks();
                    if (!plan.veinsWithin(x - VEIN_CLEAR, z - VEIN_CLEAR, x + VEIN_CLEAR, z + VEIN_CLEAR).isEmpty()) score -= VEIN_PENALTY * region;
                    if (io.github.alexlacy.dominion.core.Economy.thinBiomes().contains(plan.biomeAt(x, z))) score += THIN_BONUS * region;
                    if (score > bestScore) {
                        bestScore = score;
                        best = new Site(x, z);
                    }
                }
            }
        return best;
    }

    /** Three claim cells or more from every vein centre, the guaranteed ancient city and the sites chosen so far. */
    static boolean spaced(ContinentPlan plan, List<Site> chosen, int x, int z) {
        int cell = plan.veinCell();
        if (cell <= 0) return true;
        if (!plan.spacedFromVeins(x, z)) return false;
        int[] city = plan.ancientCity();
        if (city != null && ContinentPlan.cellGap(city[0], city[1], x, z, cell) < 3) return false;
        for (Site s : chosen) if (ContinentPlan.cellGap(s.x(), s.z(), x, z, cell) < 3) return false;
        return true;
    }

    /** strict 2: land all round (no sea, river or beach within GROUND_RADIUS) and not under mountains or peaks; 1: land all round; 0: land at the site. */
    private static boolean solidGround(ContinentPlan plan, int x, int z, int strict) {
        int reach = strict >= 1 ? GROUND_RADIUS : 0;
        for (int dx = -reach; dx <= reach; dx += 32) {
            for (int dz = -reach; dz <= reach; dz += 32) {
                String b = plan.biomeAt(x + dx, z + dz);
                if (b.contains("ocean") || b.contains("river") || b.contains("beach")) return false;
            }
        }
        if (strict < 2) return true;
        Terrain t = plan.regionAt(x, z).terrain();
        return t != Terrain.MOUNTAINS && t != Terrain.PEAKS;
    }
}
