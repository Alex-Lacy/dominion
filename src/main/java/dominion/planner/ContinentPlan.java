package dominion.planner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The supercontinent for one world: outline, biome regions on a climate gradient, and ore-vein sites.
 * Built once from the world seed; every query is a pure function of block x and z, so it is safe to call
 * from worldgen threads.
 *
 * <p>Layout: one landmass centred on 0,0, cold to the north (negative z) and hot to the south. Regions are
 * k-means cells over the land, so each is roughly one region size across. One island region sits offshore.
 */
public final class ContinentPlan {
    /** Ocean biomes by band; the deep variant is used far from the coast. */
    private static final Map<Band, String[]> OCEANS = Map.of(
            Band.FROZEN, new String[] {"minecraft:frozen_ocean", "minecraft:deep_frozen_ocean"},
            Band.BOREAL, new String[] {"minecraft:cold_ocean", "minecraft:deep_cold_ocean"},
            Band.TEMPERATE, new String[] {"minecraft:ocean", "minecraft:deep_ocean"},
            Band.WET, new String[] {"minecraft:lukewarm_ocean", "minecraft:deep_lukewarm_ocean"},
            Band.ARID, new String[] {"minecraft:warm_ocean", "minecraft:deep_lukewarm_ocean"});

    private final long seed;
    private final PlannerConfig config;
    private final ValueNoise shapeNoise;
    private final ValueNoise warpX;
    private final ValueNoise warpZ;
    private final ValueNoise climateNoise;
    private final double continentRadius;
    private final double borderSide;
    private final List<Region> regions;
    private final List<Region> islands;
    private final double islandRadius;
    private final Map<String, Set<Long>> veinChunks;
    /** With vein spacing: the biome each vein ended up in, per ore (for the checks and /dominion vein). */
    private final Map<String, List<String>> veinBiomesPlaced = new LinkedHashMap<>();
    private final int attempts;
    /** The city site the veins were placed round, or null if the city was fitted round the veins. */
    private final int @org.jspecify.annotations.Nullable [] cityFirst;

    private ContinentPlan(long seed, PlannerConfig config, int attempt) {
        this(seed, config, attempt, null);
    }

    /**
     * cityFirst: the guaranteed ancient city's site, fixed before the veins are placed so they keep clear of it
     * (see create); null to place veins first and fit the city round them.
     */
    private ContinentPlan(long seed, PlannerConfig config, int attempt, int @org.jspecify.annotations.Nullable [] cityFirst) {
        this.seed = seed;
        this.cityFirst = cityFirst;
        if (cityFirst != null) this.ancientCity = cityFirst;
        this.config = config;
        long s = seed * 31 + attempt;
        this.shapeNoise = new ValueNoise(s ^ 0x51ED);
        this.warpX = new ValueNoise(s ^ 0xA11CE);
        this.warpZ = new ValueNoise(s ^ 0xB0B);
        this.climateNoise = new ValueNoise(s ^ 0xC11A);
        this.attempts = attempt + 1;

        int r = config.regionSizeBlocks();
        long land = config.regions().stream().filter(x -> x.kind() == RegionSpec.Kind.LAND).count();
        double landArea = land * (double) r * r;
        this.continentRadius = Math.sqrt(landArea / Math.PI);
        this.borderSide = Math.sqrt(landArea / config.landFractionOfBorder());
        this.islandRadius = 0.45 * r;

        Random rng = new Random(s);
        this.regions = placeLandRegions(rng, (int) land);
        this.islands = placeIslands(rng);
        this.veinChunks = placeVeins(rng);
    }

    /** Builds the plan, re-rolling until every check passes (at most 20 tries). */
    public static ContinentPlan create(long seed, PlannerConfig config) {
        ContinentPlan plan = null, best = null;
        for (int attempt = 0; attempt < 20; attempt++) {
            plan = new ContinentPlan(seed, config, attempt);
            if (!plan.problems().isEmpty()) continue;
            // Small worlds: if the guaranteed city has nowhere to go clear of the veins, place the veins again round
            // the city's site instead, and take whichever of the two is sounder.
            if (plan.cityOverVein()) {
                ContinentPlan round = new ContinentPlan(seed, config, attempt, plan.ancientCity());
                if (round.problems().isEmpty() && round.sounder(plan)) plan = round;
            }
            if (plan.spacingGivenUp == 0 && !plan.cityOverVein()) return plan;
            // Every check passes, but a few veins couldn't keep three cells apart or the city is over a vein (which
            // worldgen then lifts above it): only very small worlds. Keep looking a while for a clean plan, else take
            // the soundest one found.
            if (best == null || plan.sounder(best)) best = plan;
            if (attempt >= 9 && best.spacingGivenUp == 0) return best;
        }
        return best != null ? best : plan;
    }

    /** True if the guaranteed ancient city is in reach of a deep vein (gold, redstone, diamond), see cityRoom. */
    private boolean cityOverDeepVein() {
        int[] city = ancientCity();
        return city != null && city.length == 2 && cityRoom(city[0], city[1]) < 0;
    }

    /** True if the guaranteed ancient city is in reach of any vein. */
    private boolean cityOverVein() {
        int[] city = ancientCity();
        return cityOverDeepVein() || (city != null && city.length == 2 && cityShallowCost(city[0], city[1]) > 0);
    }

    /**
     * Better than other: a city clear of the deep veins (else they're lifted far above their depth to keep their
     * ore), then fewer veins short of three cells apart, then the least lifting of deep veins, then the least
     * shallow vein stone in the city's reach (lifted a little, which can cost a lone vein its ore where caves riddle
     * the stone).
     */
    private boolean sounder(ContinentPlan other) {
        boolean deep = cityOverDeepVein(), otherDeep = other.cityOverDeepVein();
        if (deep != otherDeep) return !deep;
        if (spacingGivenUp != other.spacingGivenUp) return spacingGivenUp < other.spacingGivenUp;
        int[] c = ancientCity(), o = other.ancientCity();
        if (c == null || o == null || c.length != 2 || o.length != 2) return false;
        if (deep) {
            double a = cityCost(c[0], c[1]), b = other.cityCost(o[0], o[1]);
            if (a != b) return a < b;
        }
        return cityShallowCost(c[0], c[1]) < other.cityShallowCost(o[0], o[1]);
    }

    // ------------------------------------------------------------------ queries

    public PlannerConfig config() {
        return config;
    }

    public long seed() {
        return seed;
    }

    public int attempts() {
        return attempts;
    }

    public List<Region> regions() {
        return Collections.unmodifiableList(regions);
    }

    public List<Region> islands() {
        return Collections.unmodifiableList(islands);
    }

    public double continentRadius() {
        return continentRadius;
    }

    /** Side of the square world border that holds the continent and its ocean ring. */
    public double borderSide() {
        return borderSide;
    }

    /** Positive on land, negative at sea, roughly in [-1, 1]; 0 at the coastline. */
    public double landness(double x, double z) {
        double d = Math.sqrt(x * x + z * z) / continentRadius;
        double edge = 0.22 * shapeNoise.fbm(x / (0.55 * continentRadius), z / (0.55 * continentRadius), 4);
        double value = 1.0 - d + edge;
        for (Region island : islands == null ? List.<Region>of() : islands) {
            double di = Math.hypot(x - island.x(), z - island.z()) / islandRadius;
            value = Math.max(value, 0.35 * (1.0 - di));
        }
        return Math.max(-1.0, Math.min(1.0, value));
    }

    /** Value for vanilla's "continents" density input: below about -0.19 is ocean, above -0.11 is land. */
    public double continents(double x, double z) {
        double l = landness(x, z);
        return Math.max(-1.05, Math.min(1.0, -0.15 + 1.4 * l));
    }

    /** Climate position from 0 (frozen north) to 1 (hot south), with noise so bands aren't stripes. */
    public double climate(double x, double z) {
        double t = (z / continentRadius + 1.0) / 2.0 + 0.08 * climateNoise.fbm(x / (0.7 * continentRadius), z / (0.7 * continentRadius), 3);
        return Math.max(0, Math.min(1, t));
    }

    public Band bandAt(double x, double z) {
        Band[] bands = Band.values();
        return bands[Math.min(bands.length - 1, (int) (climate(x, z) * bands.length))];
    }

    /** The region whose area contains this point (land and islands); borders are warped so they look natural. */
    public Region regionAt(double x, double z) {
        double w = 0.18 * config.regionSizeBlocks();
        double f = 1.0 / (0.5 * config.regionSizeBlocks());
        double qx = x + w * warpX.fbm(x * f, z * f, 3);
        double qz = z + w * warpZ.fbm(x * f, z * f, 3);
        return nearest(qx, qz, x, z);
    }

    /** Continents value with the regions' terrain applied: the coastline is unchanged, inland ground rises or sinks per region. */
    public double terrainContinents(double x, double z) {
        double base = continents(x, z);
        double l = landness(x, z);
        if (l <= 0) {
            return base;
        }
        double t = smoothstep(0.0, 0.12, l);
        return base + (blendTerrain(x, z, true) - base) * t;
    }

    /** Erosion target in [-1, 1] blended across region borders: low in mountain regions, high in flat ones. */
    public double terrainErosion(double x, double z) {
        return blendTerrain(x, z, false);
    }

    private double blendTerrain(double x, double z, boolean continentsValue) {
        double w = 0.18 * config.regionSizeBlocks();
        double f = 1.0 / (0.5 * config.regionSizeBlocks());
        double qx = x + w * warpX.fbm(x * f, z * f, 3);
        double qz = z + w * warpZ.fbm(x * f, z * f, 3);
        double sigma = 0.28 * config.regionSizeBlocks();
        double inv = 1.0 / (2 * sigma * sigma);
        double sum = 0, weight = 0;
        for (Region r : regions) {
            double d2 = sq(qx - r.x()) + sq(qz - r.z());
            double k = Math.exp(-d2 * inv);
            sum += k * (continentsValue ? r.terrain().continents : r.terrain().erosion);
            weight += k;
        }
        for (Region r : islands) {
            double d2 = sq(x - r.x()) + sq(z - r.z());
            double k = Math.exp(-d2 * inv);
            sum += k * (continentsValue ? r.terrain().continents : r.terrain().erosion);
            weight += k;
        }
        if (weight < 1e-9) {
            Region r = nearest(qx, qz, x, z);
            return continentsValue ? r.terrain().continents : r.terrain().erosion;
        }
        return sum / weight;
    }

    private static double smoothstep(double a, double b, double v) {
        double t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private Region nearest(double qx, double qz, double x, double z) {
        Region best = null;
        double bestD = Double.MAX_VALUE;
        for (Region region : regions) {
            double d = sq(qx - region.x()) + sq(qz - region.z());
            if (d < bestD) {
                bestD = d;
                best = region;
            }
        }
        for (Region island : islands) {
            if (Math.hypot(x - island.x(), z - island.z()) < islandRadius * 0.9) {
                return island;
            }
        }
        return best;
    }

    /** Biome id at a block position, at the surface (rivers and caves are added by the biome source). */
    public String biomeAt(double x, double z) {
        double l = landness(x, z);
        if (l > 0) {
            Region region = regionAt(x, z);
            if (l < BEACH_BLOCKS / continentRadius && !islands.contains(region)) {
                String shore = shoreFor(region);
                if (shore != null) return shore;
            }
            return region.biome();
        }
        String[] oceans = OCEANS.get(bandAt(x, z));
        return l < -0.25 ? oceans[1] : oceans[0];
    }

    /** Width of beaches, in blocks. */
    public static final double BEACH_BLOCKS = 20;

    /** Sand beach for flat and rolling ground (snowy in the frozen band), stony shore below hills and mountains, none at swamps. */
    static String shoreFor(Region r) {
        return switch (r.terrain()) {
            case WETLAND -> null;
            case HILLS, MOUNTAINS, PEAKS -> "minecraft:stony_shore";
            default -> r.band() == Band.FROZEN ? "minecraft:snowy_beach" : "minecraft:beach";
        };
    }

    /** River biome for a band: frozen rivers in the frozen band. */
    public static String riverFor(Band band) {
        return band == Band.FROZEN ? "minecraft:frozen_river" : "minecraft:river";
    }

    /** Extra biomes every plan can use beyond its regions and oceans. */
    public static final List<String> EXTRA_BIOMES = List.of(
            "minecraft:beach", "minecraft:snowy_beach", "minecraft:stony_shore", "minecraft:river", "minecraft:frozen_river",
            "minecraft:lush_caves", "minecraft:dripstone_caves", "minecraft:deep_dark", "minecraft:sulfur_caves");

    /**
     * Cave biome under a region at block height y, given vanilla's "depth" (0 at the surface, about 1 per
     * 128 blocks down) and a 0..1 patch value, or null for none. Deep dark sits deep under mountains and
     * peaks; lush caves under wet and temperate land; dripstone under dry land and hills, with pockets of
     * sulfur caves under the arid band (so every vanilla cave biome exists somewhere, for Adventuring Time).
     */
    public static String caveBiome(Region r, int y, double depth, double patch) {
        if (depth < 0.25) return null;
        boolean high = r.terrain() == Terrain.MOUNTAINS || r.terrain() == Terrain.PEAKS;
        if (high && y < -16 && depth > 0.9) return "minecraft:deep_dark";
        if (patch < 0.45) return null;
        if (r.band() == Band.ARID && patch > 0.8) return "minecraft:sulfur_caves";
        if (r.band() == Band.ARID || r.terrain() == Terrain.HILLS || r.terrain() == Terrain.PLATEAU || high) return "minecraft:dripstone_caves";
        if (r.band() == Band.WET || r.band() == Band.TEMPERATE) return "minecraft:lush_caves";
        return "minecraft:dripstone_caves";
    }

    /** Every biome any plan from this preset can return (the dominion:planned biome tag must hold them all). */
    public static Set<String> possibleBiomes() {
        return possibleBiomes(PlannerConfig.defaults());
    }

    /** Every biome any plan with these settings can return. */
    public static Set<String> possibleBiomes(PlannerConfig config) {
        Set<String> out = new HashSet<>();
        config.regions().forEach(r -> out.add(r.biome()));
        OCEANS.values().forEach(o -> Collections.addAll(out, o));
        out.addAll(EXTRA_BIOMES);
        return out;
    }

    /** Every biome this plan can return, for the biome source's possible-biomes list. */
    public Set<String> allBiomes() {
        Set<String> out = new HashSet<>();
        regions.forEach(r -> out.add(r.biome()));
        islands.forEach(r -> out.add(r.biome()));
        OCEANS.values().forEach(o -> Collections.addAll(out, o));
        out.addAll(EXTRA_BIOMES);
        return out;
    }

    /** Vein types with a vein reaching into the block box x0..x1, z0..z1 (within its radius of its centre chunk). */
    public List<String> veinsWithin(double x0, double z0, double x1, double z1) {
        List<String> out = new ArrayList<>();
        for (VeinSpec v : config.veins()) {
            Set<Long> chunks = veinChunks.get(v.name());
            if (chunks == null) continue;
            for (long c : chunks) {
                double cx = unpackX(c) * 16 + 8, cz = unpackZ(c) * 16 + 8;
                double dx = Math.max(0, Math.max(x0 - cx, cx - x1)), dz = Math.max(0, Math.max(z0 - cz, cz - z1));
                if (dx * dx + dz * dz <= (double) v.radius() * v.radius()) {
                    out.add(v.name());
                    break;
                }
            }
        }
        return out;
    }

    /** Blocks round the guaranteed ancient city's site that are deep dark below y -16, whatever the depth. */
    public static final int CITY_DEEP_DARK_RADIUS = 112;

    private volatile int[] ancientCity;

    /**
     * The guaranteed ancient city's site, {x, z} at the middle of its start chunk, or null with no mountains or
     * peaks. Its middle keeps {@link #CITY_CENTRE_CLEAR} blocks from every region centre (where players found), and
     * of the spots that do, the one furthest from them wins, as for strongholds (with none, the furthest spot).
     * Then under the thinnest mountain or peak region whose biome holds no ore vein in this world (the thinnest
     * of all of them if every one does; thinness is the biome's count of resources without veins,
     * Economy.richness, ties to the region listed first), and three claim cells from every vein centre, like veins
     * from each other; if no spot in any such region keeps that, the spot furthest from the veins.
     */
    public int @org.jspecify.annotations.Nullable [] ancientCity() {
        int[] cached = ancientCity;
        if (cached != null) return cached.length == 0 ? null : cached;
        Map<String, Integer> rich = dominion.core.Economy.richness();
        List<Region> high = new ArrayList<>();
        Map<Region, Integer> key = new HashMap<>();
        for (Region r : regions) {
            if (r.terrain() != Terrain.MOUNTAINS && r.terrain() != Terrain.PEAKS) continue;
            boolean vein = false;
            for (VeinSpec v : config.veins()) {
                for (String b : veinBiomes(v.name())) if ((b.contains(":") ? b : "minecraft:" + b).equals(r.biome())) vein = true;
            }
            high.add(r);
            key.put(r, (vein ? 1000 : 0) + rich.getOrDefault(r.biome(), 99));
        }
        high.sort(java.util.Comparator.comparingInt(key::get)); // stable: ties keep the listed order
        // Best spot per tier, over the regions in that order: 2 = clear of every vein's stone and spaced three
        // cells from every vein centre, 1 = clear of deep veins' stone, and of as many shallow veins as can be,
        // 0 = the least lifting of deep veins. (Veins in a city's reach are lifted above its roof, which shallow ones
        // barely notice unless the ground over them is low: see OreVeinStructure.)
        int[][] tier = new int[3][];
        double fallbackRoom = Double.NEGATIVE_INFINITY, shallowBest = Double.MAX_VALUE;
        // No spot clear of every region centre (small worlds): the furthest from them, keeping off vein stone if it can.
        int[][] furthest = new int[3][];
        double[] furthestGap = {-1, -1, -1};
        for (Region r : high) {
            double reach = Math.max(0.6 * config.regionSizeBlocks(), CITY_CENTRE_CLEAR + 32);
            int[] spaced = null, clear = null;
            double spacedGap = -1, clearGap = -1;
            for (int x = (int) Math.floor((r.x() - reach) / 16); x <= (int) Math.floor((r.x() + reach) / 16); x++) {
                for (int z = (int) Math.floor((r.z() - reach) / 16); z <= (int) Math.floor((r.z() + reach) / 16); z++) {
                    int bx = x * 16 + 8, bz = z * 16 + 8;
                    if (!regionAt(bx, bz).equals(r) || landness(bx, bz) <= 0 || nearRegionCentre(bx, bz)) continue;
                    double gap = centreGap(bx, bz);
                    double room = cityRoom(bx, bz), shallow = room >= 0 ? cityShallowCost(bx, bz) : 0;
                    int fit = room < 0 ? 0 : shallow > 0 ? 1 : 2;
                    if (gap > furthestGap[fit]) {
                        furthestGap[fit] = gap;
                        furthest[fit] = new int[] {bx, bz};
                    }
                    if (gap < CITY_CENTRE_CLEAR) continue;
                    // Of the good spots, the one furthest from every region centre (where players found), as strongholds.
                    if (room >= 0 && shallow == 0 && spacedFromVeins(bx, bz) && gap > spacedGap) {
                        spacedGap = gap;
                        spaced = new int[] {bx, bz};
                    }
                    if (room >= 0 && shallow == 0 && gap > clearGap) {
                        clearGap = gap;
                        clear = new int[] {bx, bz};
                    }
                    // Clear of deep veins but over a shallow one (small worlds): the one over the least of them.
                    if (room >= 0 && shallow > 0 && shallow < shallowBest) {
                        shallowBest = shallow;
                        if (tier[1] == null || cityShallowCost(tier[1][0], tier[1][1]) > 0) tier[1] = new int[] {bx, bz};
                    }
                    // No clear spot: lift deep veins as little as possible, and from the commonest ores (a lone diamond
                    // vein matters far more than one of several gold veins).
                    double cost = -cityCost(bx, bz);
                    if (cost > fallbackRoom) {
                        fallbackRoom = cost;
                        tier[0] = new int[] {bx, bz};
                    }
                }
            }
            if (spaced != null && tier[2] == null) tier[2] = spaced;
            if (clear != null && (tier[1] == null || cityShallowCost(tier[1][0], tier[1][1]) > 0)) tier[1] = clear;
        }
        int[] c = tier[2] != null ? tier[2] : tier[1] != null ? tier[1] : tier[0] != null ? tier[0]
                : furthest[2] != null ? furthest[2] : furthest[1] != null ? furthest[1] : furthest[0];
        if (c == null && !high.isEmpty()) {
            Region r = high.get(0); // no land at all in a mountain region: its own middle, as before
            c = new int[] {Math.floorDiv((int) Math.round(r.x()), 16) * 16 + 8, Math.floorDiv((int) Math.round(r.z()), 16) * 16 + 8};
        }
        ancientCity = c == null ? new int[0] : c;
        return c;
    }

    /**
     * How far the guaranteed city's middle keeps from every region centre: the founding block's reach (96, a 3 by 3
     * of 64-block cells round the centre's cell) plus the city's own spread (about 56). So founding at a region centre
     * never takes in the city.
     */
    public static final int CITY_CENTRE_CLEAR = 152;

    /** Distance from a point to the nearest region centre. */
    double centreGap(double x, double z) {
        double best = Double.MAX_VALUE;
        for (Region g : regions) best = Math.min(best, Math.hypot(x - g.x(), z - g.z()));
        return best;
    }

    /** Blocks an ancient city carves round its middle (as nearHollowStructure counts it). */
    static final int CITY_KEEP_OUT = 112;

    /**
     * Top of what an ancient city carves: its tallest piece ends at y -21 (the city centre, anchored at -27), plus
     * the terrain it shapes round its pieces. A vein whose bottom is above this is safe over a city.
     */
    public static final int CITY_ROOF = -12;

    /**
     * How much shallow vein stone (coal, copper, iron, lapis) a city here has in reach: each vein's overlap in
     * blocks, divided by its ore's vein count. Those veins are lifted over the city, which can cost them stone where
     * the ground over them is low.
     */
    double cityShallowCost(double x, double z) {
        double cost = 0;
        for (VeinSpec v : config.veins()) {
            Set<Long> set = veinChunks.get(v.name());
            if (set == null || cityLift(v) > CITY_LIFT_OK) continue;
            for (long c : set) {
                double d = Math.hypot(unpackX(c) * 16 + 8 - x, unpackZ(c) * 16 + 8 - z);
                double overlap = v.radius() + CITY_KEEP_OUT + SPREAD_HOLLOW_MARGIN - d;
                if (overlap > 0) cost += overlap / Math.max(1, set.size());
            }
        }
        return cost;
    }

    /** Veins that need to rise at most this far to clear a city's roof (coal, copper, iron, lapis) simply do. */
    static final int CITY_LIFT_OK = 16;

    /** Blocks a vein of this ore must rise, from the lowest it would sit, for its bottom to clear a city's roof. */
    static int cityLift(VeinSpec v) {
        int lowest = OreEconomy.VEIN_DEPTH.getOrDefault(v.name(), 0) - 8 - v.halfHeight();
        return Math.max(0, CITY_ROOF - lowest);
    }

    /**
     * True if a vein here (centre and radius) is within the guaranteed city's reach, so worldgen keeps its bottom
     * above the city's roof (see OreVeinStructure).
     */
    public boolean overAncientCity(double x, double z, int radius) {
        int[] city = ancientCity();
        return city != null && city.length == 2 && Math.hypot(city[0] - x, city[1] - z) <= radius + CITY_KEEP_OUT + SPREAD_HOLLOW_MARGIN;
    }

    /**
     * Room between a city here and the nearest deep vein's stone (gold, redstone, diamond: ores too deep to lift
     * over a city's roof): distance to each vein centre less that vein's radius, the city's keep-out and the
     * solver's margin; negative if the city would carve one. Shallow veins in reach are lifted over the city instead.
     */
    double cityRoom(double x, double z) {
        double room = Double.MAX_VALUE;
        for (VeinSpec v : config.veins()) {
            Set<Long> set = veinChunks.get(v.name());
            if (set == null || cityLift(v) <= CITY_LIFT_OK) continue;
            for (long c : set) {
                double d = Math.hypot(unpackX(c) * 16 + 8 - x, unpackZ(c) * 16 + 8 - z);
                room = Math.min(room, d - v.radius() - CITY_KEEP_OUT - SPREAD_HOLLOW_MARGIN);
            }
        }
        return room;
    }

    /**
     * What a city here costs the deep veins in its reach, which worldgen must lift far from their depth to keep
     * them: each one's lift, divided by its ore's vein count (one of several gold veins matters less than a lone diamond).
     */
    double cityCost(double x, double z) {
        double cost = 0;
        for (VeinSpec v : config.veins()) {
            Set<Long> set = veinChunks.get(v.name());
            int lift = cityLift(v);
            if (set == null || lift <= CITY_LIFT_OK) continue;
            for (long c : set) {
                double d = Math.hypot(unpackX(c) * 16 + 8 - x, unpackZ(c) * 16 + 8 - z);
                double overlap = v.radius() + CITY_KEEP_OUT + SPREAD_HOLLOW_MARGIN - d;
                if (overlap > 0) cost += (lift + overlap / 100.0) / Math.max(1, set.size());
            }
        }
        return cost;
    }

    /** How far guaranteed structures (the ancient city, strongholds) keep from region centres: 64 blocks or half a region. */
    public double foundingClear() {
        return Math.min(FOUNDING_CLEAR, 0.5 * config.regionSizeBlocks());
    }

    public static final int FOUNDING_CLEAR = 64;

    /** Is a point within foundingClear() of any region centre? */
    public boolean nearRegionCentre(double x, double z) {
        double d = foundingClear();
        for (Region g : regions) if (Math.hypot(x - g.x(), z - g.z()) < d) return true;
        return false;
    }

    /** Claim cell size the vein spacing is counted in (spacing / 3 blocks), or 0 with no spaced veins. */
    public int veinCell() {
        int sp = 0;
        for (VeinSpec v : config.veins()) sp = Math.max(sp, v.spacing());
        return sp / 3;
    }

    /** Fewest claim cells (Chebyshev) from a point to any vein centre; a large number with no spaced veins. */
    public int veinCellGap(double x, double z) {
        int cell = veinCell();
        if (cell <= 0) return 1000;
        int best = 1000;
        for (Set<Long> set : veinChunks.values()) {
            for (long c : set) best = Math.min(best, cellGap(unpackX(c) * 16 + 8, unpackZ(c) * 16 + 8, x, z, cell));
        }
        return best;
    }

    /** Three claim cells or more from every vein centre, the vein spacing rule. */
    public boolean spacedFromVeins(double x, double z) {
        return veinCellGap(x, z) >= 3;
    }

    /** The guaranteed ancient city's region, or null. */
    public @org.jspecify.annotations.Nullable Region ancientCityRegion() {
        int[] c = ancientCity();
        return c == null ? null : regionAt(c[0], c[1]);
    }

    /** True if a vein of this type starts in the given chunk. */
    public boolean isVeinChunk(String vein, int chunkX, int chunkZ) {
        Set<Long> set = veinChunks.get(vein);
        return set != null && set.contains(pack(chunkX, chunkZ));
    }

    public Map<String, Set<Long>> veinChunks() {
        return Collections.unmodifiableMap(veinChunks);
    }

    public static long pack(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public static int unpackX(long packed) {
        return (int) (packed >> 32);
    }

    public static int unpackZ(long packed) {
        return (int) packed;
    }

    /** Pairs of regions that share a border, found by sampling. */
    public Set<List<Integer>> adjacency() {
        Set<List<Integer>> pairs = new HashSet<>();
        double step = config.regionSizeBlocks() / 12.0;
        double lim = continentRadius * 1.3;
        for (double x = -lim; x <= lim; x += step) {
            for (double z = -lim; z <= lim; z += step) {
                if (landness(x, z) <= 0) {
                    continue;
                }
                Region a = regionAt(x, z);
                Region b = regionAt(x + step, z);
                Region c = regionAt(x, z + step);
                for (Region o : new Region[] {b, c}) {
                    if (o != a && landness(x, z) > 0 && regions.contains(a) && regions.contains(o)) {
                        pairs.add(List.of(Math.min(a.index(), o.index()), Math.max(a.index(), o.index())));
                    }
                }
            }
        }
        return pairs;
    }

    /** Checks the design requires; empty when the plan is good. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        regions.forEach(r -> counts.merge(r.biome(), 1, Integer::sum));
        for (RegionSpec spec : config.regions()) {
            if (spec.kind() == RegionSpec.Kind.LAND && counts.getOrDefault(spec.biome(), 0) != 1) {
                out.add(spec.biome() + " appears " + counts.getOrDefault(spec.biome(), 0) + " times");
            }
        }
        for (Region r : regions) {
            if (landness(r.x(), r.z()) <= 0.02 || regionAt(r.x(), r.z()) != r) {
                out.add(r.biome() + " region centre is not inside its own land");
            }
        }
        for (List<Integer> pair : adjacency()) {
            Region a = regions.get(pair.get(0)), b = regions.get(pair.get(1));
            if (!a.band().compatibleWith(b.band())) {
                out.add(a.biome() + " borders " + b.biome());
            }
        }
        for (VeinSpec vein : config.veins()) {
            Set<Long> chunks = veinChunks.getOrDefault(vein.name(), Set.of());
            int expected = 0;
            if (vein.spacing() > 0) {
                expected = vein.homes().stream().anyMatch(this::hasRegion) ? vein.count() : 0;
            } else {
                int[] share = veinShares(vein);
                for (int h = 0; h < vein.homes().size(); h++) expected += share[h] * homeRegions(vein.homes().get(h)).size();
            }
            if (chunks.size() != expected) {
                out.add(vein.name() + " has " + chunks.size() + " vein sites, expected " + expected);
            }
            for (long c : chunks) {
                double bx = unpackX(c) * 16 + 8, bz = unpackZ(c) * 16 + 8;
                if (vein.homes().stream().noneMatch(h -> veinSiteOk(h, bx, bz, vein.radius()))) {
                    out.add(vein.name() + " vein at chunk " + unpackX(c) + "," + unpackZ(c) + " is not well inside its home biome and inland");
                }
            }
        }
        out.addAll(bandFloorProblems());
        return out;
    }

    /**
     * With the solver (random or listed ore homes): every climate band that has land, and that some ore could
     * go to, must host at least one ore type, or a whole band of players would have no ore of their own.
     * Ordered (FIXED) worlds skip this, so their plans come out exactly as before.
     */
    List<String> bandFloorProblems() {
        List<String> out = new ArrayList<>();
        if (!config.oreHomes().solver()) return out;
        Map<String, Band> bandOf = new HashMap<>();
        for (Region r : regions) bandOf.put(r.biome(), r.band());
        Set<Band> reachable = java.util.EnumSet.noneOf(Band.class), hosted = java.util.EnumSet.noneOf(Band.class);
        for (VeinSpec v : config.veins()) {
            if (v.spacing() <= 0 || v.count() == 0) continue;
            for (String h : v.homes()) if (bandOf.containsKey(h)) reachable.add(bandOf.get(h));
            for (String b : veinBiomesPlaced.getOrDefault(v.name(), List.of())) if (bandOf.containsKey(b)) hosted.add(bandOf.get(b));
        }
        for (Band b : reachable) if (!hosted.contains(b)) out.add(b.name().toLowerCase(java.util.Locale.ROOT) + " band hosts no ore");
        return out;
    }

    private List<Region> homeRegions(String biome) {
        List<Region> out = new ArrayList<>(regions.stream().filter(r -> r.biome().equals(biome)).toList());
        islands.stream().filter(r -> r.biome().equals(biome)).forEach(out::add);
        return out;
    }

    /**
     * Veins per region of each home: the count shared out evenly over the homes this world has. When it doesn't
     * divide evenly, the world's seed picks which homes get the extra vein (so with fewer veins than homes,
     * some homes have none).
     */
    int[] veinShares(VeinSpec vein) {
        List<Integer> present = new ArrayList<>();
        for (int h = 0; h < vein.homes().size(); h++) if (hasRegion(vein.homes().get(h))) present.add(h);
        int[] share = new int[vein.homes().size()];
        if (present.isEmpty()) return share;
        int base = vein.count() / present.size(), extra = vein.count() % present.size();
        for (int h : present) share[h] = base;
        if (extra > 0) {
            List<Integer> order = new ArrayList<>(present);
            java.util.Collections.shuffle(order, new Random(seed * 31 + vein.name().hashCode()));
            for (int i = 0; i < extra; i++) share[order.get(i)]++;
        }
        return share;
    }

    /** Home biomes of an ore that actually have a vein in this world. */
    public List<String> veinBiomes(String ore) {
        List<String> out = new ArrayList<>();
        for (VeinSpec v : config.veins()) {
            if (!v.name().equals(ore)) continue;
            if (v.spacing() > 0) {
                for (String b : veinBiomesPlaced.getOrDefault(ore, List.of())) if (!out.contains(b)) out.add(b);
                continue;
            }
            int[] share = veinShares(v);
            for (int h = 0; h < share.length; h++) if (share[h] > 0) out.add(v.homes().get(h));
        }
        return out;
    }

    private boolean hasRegion(String biome) {
        return regions.stream().anyMatch(r -> r.biome().equals(biome)) || islands.stream().anyMatch(r -> r.biome().equals(biome));
    }

    // ------------------------------------------------------------------ construction

    private List<Region> placeLandRegions(Random rng, int count) {
        // Sample the land, then k-means it into `count` cells of roughly equal area.
        List<double[]> samples = new ArrayList<>();
        double lim = continentRadius * 1.35;
        while (samples.size() < count * 120) {
            double x = (rng.nextDouble() * 2 - 1) * lim, z = (rng.nextDouble() * 2 - 1) * lim;
            if (landness(x, z) > 0.04) {
                samples.add(new double[] {x, z});
            }
        }
        double[][] centres = new double[count][];
        for (int i = 0; i < count; i++) {
            centres[i] = samples.get(rng.nextInt(samples.size())).clone();
        }
        for (int iter = 0; iter < 25; iter++) {
            double[][] sum = new double[count][3];
            for (double[] p : samples) {
                int best = nearest(centres, p[0], p[1]);
                sum[best][0] += p[0];
                sum[best][1] += p[1];
                sum[best][2]++;
            }
            for (int i = 0; i < count; i++) {
                if (sum[i][2] > 0) {
                    centres[i] = new double[] {sum[i][0] / sum[i][2], sum[i][1] / sum[i][2]};
                } else {
                    centres[i] = samples.get(rng.nextInt(samples.size())).clone();
                }
            }
        }

        // Climate gradient: sort centres cold to hot, then hand out biomes band by band, shuffled within a band.
        List<double[]> sorted = new ArrayList<>(List.of(centres));
        sorted.sort((a, b) -> Double.compare(climate(a[0], a[1]), climate(b[0], b[1])));
        List<RegionSpec> specs = new ArrayList<>(config.regions().stream().filter(x -> x.kind() == RegionSpec.Kind.LAND).toList());
        Map<Band, List<RegionSpec>> byBand = new LinkedHashMap<>();
        for (Band band : Band.values()) {
            byBand.put(band, new ArrayList<>());
        }
        specs.forEach(spec -> byBand.get(spec.band()).add(spec));
        List<RegionSpec> ordered = new ArrayList<>();
        for (List<RegionSpec> group : byBand.values()) {
            Collections.shuffle(group, rng);
            ordered.addAll(group);
        }
        List<Region> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            RegionSpec spec = ordered.get(i);
            out.add(new Region(i, spec.biome(), spec.band(), sorted.get(i)[0], sorted.get(i)[1], spec.terrain()));
        }
        return out;
    }

    private List<Region> placeIslands(Random rng) {
        List<Region> out = new ArrayList<>();
        int i = 1000;
        for (RegionSpec spec : config.regions()) {
            if (spec.kind() != RegionSpec.Kind.ISLAND) {
                continue;
            }
            // Offshore on the side matching its band, in open water past the coast.
            double angle = rng.nextDouble() * Math.PI * 2;
            double x = 0, z = 0;
            for (double dist = 1.15; dist < 1.6; dist += 0.02) {
                x = Math.cos(angle) * continentRadius * dist;
                z = Math.sin(angle) * continentRadius * dist;
                if (landness(x, z) < -0.12) {
                    break;
                }
            }
            out.add(new Region(i++, spec.biome(), spec.band(), x, z, spec.terrain()));
        }
        return out;
    }

    /** A vein must sit well inside its home region and well inland, so none ends up under the sea or in the next biome. */
    boolean veinSiteOk(String home, double x, double z, int radius) {
        if (!home.equals(biomeAt(x, z))) return false;
        double margin = (radius + 24) / continentRadius;
        if (landness(x, z) < margin) return false;
        double r = 0.6 * radius;
        return home.equals(biomeAt(x + r, z)) && home.equals(biomeAt(x - r, z))
                && home.equals(biomeAt(x, z + r)) && home.equals(biomeAt(x, z - r));
    }

    /**
     * Vanilla structures that hollow out a big block of stone underground, by their structure-set placement
     * (spacing and separation in chunks, salt), whether they only appear under high ground (ancient cities need
     * deep dark, which this plan puts under mountains), and how far around their start they reach.
     */
    private static final int[][] HOLLOW_STRUCTURES = {
            {24, 8, 20083232, 1, 112}, // ancient cities
            {34, 12, 94251327, 0, 64}, // trial chambers
    };

    /**
     * True if a vein here would overlap an ancient city or trial chamber, which would carve it away. Uses the same
     * random-spread maths as vanilla (WorldgenRandom.setLargeFeatureWithSalt is java.util.Random seeded this way).
     */
    public boolean nearHollowStructure(double x, double z, int radius) {
        if (cityFirst != null && Math.hypot(cityFirst[0] - x, cityFirst[1] - z) <= radius + CITY_KEEP_OUT + SPREAD_HOLLOW_MARGIN) return true;
        int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
        for (int[] st : HOLLOW_STRUCTURES) {
            int spacing = st[0], spread = st[0] - st[1];
            double keepOut = radius + st[4];
            int reach = (int) Math.ceil(keepOut / 16) + 1;
            for (int gx = Math.floorDiv(cx - reach, spacing); gx <= Math.floorDiv(cx + reach, spacing); gx++) {
                for (int gz = Math.floorDiv(cz - reach, spacing); gz <= Math.floorDiv(cz + reach, spacing); gz++) {
                    Random r = new Random(gx * 341873128712L + gz * 132897987541L + seed + st[2]);
                    int px = gx * spacing + r.nextInt(spread), pz = gz * spacing + r.nextInt(spread);
                    double bx = px * 16 + 8, bz = pz * 16 + 8;
                    if (Math.hypot(bx - x, bz - z) > keepOut) continue;
                    if (st[3] == 1) {
                        Terrain t = regionAt(bx, bz).terrain();
                        if (landness(bx, bz) <= 0 || (t != Terrain.MOUNTAINS && t != Terrain.PEAKS)) continue;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Spaced veins (spacing > 0): no two vein centres, of any ore, closer than the spacing along both x and z.
     * Rare ores go first (fewest veins), so they get the biomes their lists start with. Vein i of an ore goes to
     * biome i of its list, looping; if that biome has no site far enough from every vein so far, the next biome
     * in the list is tried, and so on round the list. Only if no biome on the list has room does a vein give up
     * the spacing (counted in {@link #spacingGivenUp()}).
     */
    private void placeSpacedVeins(Random rng, Map<String, Set<Long>> out, List<double[]> placedVeins) {
        // Several tries, keeping the one where the fewest veins had to leave their own biome on the list.
        SpacedTry best = null;
        for (int t = 0; t < 150 && (best == null || best.score() > 0); t++) {
            SpacedTry next = spacedTry(new Random(rng.nextLong()));
            if (best == null || next.score() < best.score()) best = next;
        }
        if (best == null) return;
        out.putAll(best.chunks);
        veinBiomesPlaced.putAll(best.biomes);
        placedVeins.addAll(best.placed);
        spacingGivenUp = best.givenUp;
        movedOn = best.moved;
    }

    /** One arrangement of the spaced veins: chunks and biomes per ore, every centre, and how it went. */
    private static final class SpacedTry {
        final Map<String, Set<Long>> chunks = new LinkedHashMap<>();
        final Map<String, List<String>> biomes = new LinkedHashMap<>();
        final List<double[]> placed = new ArrayList<>();
        int givenUp, moved;

        int score() {
            return givenUp * 1000 + moved;
        }
    }

    private SpacedTry spacedTry(Random rng) {
        SpacedTry out = new SpacedTry();
        List<double[]> placedVeins = out.placed;
        double jitter = 0.55 * config.regionSizeBlocks();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < config.veins().size(); i++) if (config.veins().get(i).spacing() > 0) order.add(i);
        order.sort(java.util.Comparator.comparingInt(i -> config.veins().get(i).count()));
        for (int oreIndex : order) {
            VeinSpec vein = config.veins().get(oreIndex);
            Set<Long> chunks = new HashSet<>();
            List<String> biomes = new ArrayList<>();
            List<String> list = new ArrayList<>(vein.homes().stream().filter(this::hasRegion).toList());
            boolean solver = config.oreHomes().solver();
            // With the solver the list is a pool, not an order: shuffled per world, so ties fall differently.
            if (solver) java.util.Collections.shuffle(list, rng);
            Map<Region, Integer> perRegion = new java.util.HashMap<>();
            for (int i = 0; i < vein.count() && !list.isEmpty(); i++) {
                Long site = null; // packed chunk (any value, negative too)
                String where = null;
                if (solver) {
                    // Biome and spot together: a biome this ore doesn't hold yet beats one it does, a spot clear of
                    // ancient cities and trial chambers beats one that isn't, a biome no other ore holds beats one that has an ore, a spot well inland beats one near the coast, then the spot
                    // furthest from every vein so far.
                    // Version 2: of sites that tie, one in a thin biome (fewer than 3 resources) wins.
                    double bestScore = Double.NEGATIVE_INFINITY;
                    Region bestRegion = null;
                    boolean bestThin = false;
                    for (String home : list) {
                        boolean thin = config.oreHomes().thinTiebreak() && dominion.core.Economy.thinBiomes().contains(home);
                        boolean usedHere = biomes.contains(home);
                        boolean otherOre = false;
                        for (List<String> bl : out.biomes.values()) if (bl.contains(home)) otherOre = true;
                        for (Region region : homeRegions(home)) {
                            Long c = findVeinSite(rng, vein, oreIndex, home, region, jitter, placedVeins, vein.spacing(), chunks, true);
                            if (c == null) continue;
                            double bx = unpackX(c) * 16 + 8, bz = unpackZ(c) * 16 + 8, near = 1e6;
                            for (double[] pv : placedVeins) near = Math.min(near, Math.hypot(pv[0] - bx, pv[1] - bz));
                            double score = Math.min(near, 1e5) - (usedHere ? 1e7 : 0) - (otherOre ? 5e5 : 0)
                                    - (nearHollowStructure(bx, bz, vein.radius() + SPREAD_HOLLOW_MARGIN) ? 1e6 : 0)
                                    + (landness(bx, bz) >= SPREAD_INLAND ? 2e5 : 0);
                            if (score > bestScore || (score == bestScore && thin && !bestThin)) {
                                bestScore = score;
                                bestThin = thin;
                                site = c;
                                where = home;
                                bestRegion = region;
                            }
                        }
                    }
                    if (site != null) perRegion.merge(bestRegion, 1, Integer::sum);
                }
                // Strictly spaced first, round the whole list; then, only if that fails, the old looser rule.
                for (int pass = 0; pass < 2 && site == null; pass++) {
                    for (int k = 0; k < list.size() && site == null; k++) {
                        String home = list.get((i + k) % list.size());
                        List<Region> rs = new ArrayList<>(homeRegions(home));
                        rs.sort(java.util.Comparator.comparingInt(x -> perRegion.getOrDefault(x, 0)));
                        for (Region region : rs) {
                            site = findVeinSite(rng, vein, oreIndex, home, region, jitter, placedVeins, pass == 0 ? vein.spacing() : 0, chunks);
                            if (site != null) {
                                where = home;
                                perRegion.merge(region, 1, Integer::sum);
                                if (k > 0) out.moved++;
                                break;
                            }
                        }
                    }
                    if (pass == 1 && site != null) out.givenUp++;
                }
                if (site == null) continue;
                chunks.add(site);
                biomes.add(where);
                placedVeins.add(new double[] {unpackX(site) * 16 + 8, unpackZ(site) * 16 + 8, vein.radius(), oreIndex});
            }
            out.chunks.put(vein.name(), chunks);
            out.biomes.put(vein.name(), biomes);
        }
        return out;
    }

    /** Veins that went to a later biome on their list because their own had no room (for the smoke report). */
    private int movedOn;

    public int veinsMovedOn() {
        return movedOn;
    }

    /** Veins that couldn't keep the spacing anywhere on their list (0 in a sound world). */
    private int spacingGivenUp;

    public int spacingGivenUp() {
        return spacingGivenUp;
    }

    /** Cells between two points' claim cells, along whichever of x and z is further (Chebyshev). */
    public static int cellGap(double ax, double az, double bx, double bz, int cell) {
        int c = Math.max(1, cell);
        return Math.max(Math.abs(Math.floorDiv((int) Math.floor(ax), c) - Math.floorDiv((int) Math.floor(bx), c)),
                Math.abs(Math.floorDiv((int) Math.floor(az), c) - Math.floorDiv((int) Math.floor(bz), c)));
    }

    /** A chunk for one vein in this region (packed), or null. spacing 0 = only the old overlap rules. */
    private @org.jspecify.annotations.Nullable Long findVeinSite(Random rng, VeinSpec vein, int oreIndex, String home, Region region, double jitter,
                              List<double[]> placedVeins, int spacing, Set<Long> taken) {
        return findVeinSite(rng, vein, oreIndex, home, region, jitter, placedVeins, spacing, taken, false);
    }

    /**
     * As above. spread false: of the good sites, the one that packs closest to the veins already placed (but no
     * closer than the spacing), which leaves the most room for the rest so crowded biomes still fit their veins
     * (the ordered placement). spread true: the one furthest from them (the solver, which picks the biome too).
     */
    private @org.jspecify.annotations.Nullable Long findVeinSite(Random rng, VeinSpec vein, int oreIndex, String home, Region region, double jitter,
                              List<double[]> placedVeins, int spacing, Set<Long> taken, boolean spread) {
        Long best = null;
        double bestD = Double.MAX_VALUE;
        for (int pass = 0; pass < 2 && best == null; pass++) {
            List<Long> sites = sitesFor(home, region, vein.radius(), jitter, pass == 0);
            int start = sites.isEmpty() ? 0 : rng.nextInt(sites.size()), good = 0;
            for (int n = 0; n < sites.size() && good < 80; n++) {
                long site = sites.get((start + n * 7919) % sites.size()); // a spread-out walk through the list
                if (taken.contains(site)) continue;
                double bx = unpackX(site) * 16 + 8, bz = unpackZ(site) * 16 + 8;
                boolean clash = false;
                double nearest = 1e9;
                for (double[] p : placedVeins) {
                    // Claim cells are spacing / 3 blocks, from 0: two vein centres need cells 3 or more apart.
                    if (spacing > 0 && cellGap(p[0], p[1], bx, bz, spacing / 3) < 3) {
                        clash = true;
                        break;
                    }
                    // Keep veins from eating each other's stone, as before.
                    boolean sameOre = p[3] == oreIndex;
                    double need = (p[2] + vein.radius()) * (sameOre ? 1.0 : 0.8);
                    if (Math.hypot(p[0] - bx, p[1] - bz) < need) {
                        clash = true;
                        break;
                    }
                    nearest = Math.min(nearest, Math.max(Math.abs(p[0] - bx), Math.abs(p[1] - bz)));
                }
                if (clash) continue;
                good++;
                // Spread: the furthest site, but one well inland beats any near the coast, where the ground is low,
                // aquifers flood the stone and a vein comes out thin.
                // And one well clear of ancient cities and trial chambers beats one at the edge of their keep-out.
                double d = spread ? -nearest - (landness(bx, bz) >= SPREAD_INLAND ? 1e8 : 0)
                        - (nearHollowStructure(bx, bz, vein.radius() + SPREAD_HOLLOW_MARGIN) ? 0 : 1e9) : nearest;
                if (d < bestD) {
                    bestD = d;
                    best = site;
                }
            }
        }
        return best;
    }

    /** With the solver, sites at least this far inland (landness) come before any nearer the coast. */
    static final double SPREAD_INLAND = 0.15;
    /**
     * With the solver, extra blocks kept clear of ancient cities and trial chambers: a city's pieces reach past
     * the 112 blocks the ordered placement allows (a 4-player smoke world lost a diamond vein to one 122 blocks out).
     * Not used by the ordered placement, so its saved worlds keep their veins.
     */
    static final int SPREAD_HOLLOW_MARGIN = 32;

    /** Chunks in a region where a vein of this radius may sit, worked out once per plan (pass 0: clear of hollow structures). */
    private final Map<String, List<Long>> siteCache = new java.util.HashMap<>();

    private List<Long> sitesFor(String home, Region region, int radius, double jitter, boolean clearOfHollows) {
        String key = home + "@" + region.x() + "," + region.z() + "/" + radius + "/" + clearOfHollows;
        return siteCache.computeIfAbsent(key, k -> {
            List<Long> out = new ArrayList<>();
            int x0 = (int) Math.floor((region.x() - jitter) / 16), x1 = (int) Math.floor((region.x() + jitter) / 16);
            int z0 = (int) Math.floor((region.z() - jitter) / 16), z1 = (int) Math.floor((region.z() + jitter) / 16);
            for (int cx = x0; cx <= x1; cx++) {
                for (int cz = z0; cz <= z1; cz++) {
                    double bx = cx * 16 + 8, bz = cz * 16 + 8;
                    if (!veinSiteOk(home, bx, bz, radius)) continue;
                    if (clearOfHollows && nearHollowStructure(bx, bz, radius)) continue;
                    out.add(pack(cx, cz));
                }
            }
            return out;
        });
    }

    private Map<String, Set<Long>> placeVeins(Random rng) {
        Map<String, Set<Long>> out = new LinkedHashMap<>();
        double jitter = 0.35 * config.regionSizeBlocks();
        List<double[]> placedVeins = new ArrayList<>(); // x, z, radius, ore index
        placeSpacedVeins(rng, out, placedVeins);
        int oreIndex = -1;
        for (VeinSpec vein : config.veins()) {
            oreIndex++;
            if (vein.spacing() > 0) continue;
            Set<Long> chunks = new HashSet<>();
            int[] share = veinShares(vein);
            for (int hi = 0; hi < vein.homes().size(); hi++) {
                String home = vein.homes().get(hi);
                for (Region region : homeRegions(home)) {
                    int placed = 0;
                    for (int tries = 0; placed < share[hi] && tries < 2000; tries++) {
                        double x = region.x() + (rng.nextDouble() * 2 - 1) * jitter;
                        double z = region.z() + (rng.nextDouble() * 2 - 1) * jitter;
                        int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
                        if (!veinSiteOk(home, cx * 16 + 8, cz * 16 + 8, vein.radius())
                                || (tries < 1500 && nearHollowStructure(cx * 16 + 8, cz * 16 + 8, vein.radius()))) {
                            continue;
                        }
                        // Keep veins apart so they don't eat each other's stone. Late in the search, veins of
                        // different ores may share ground (they sit at different depths).
                        boolean clash = false;
                        for (double[] p : placedVeins) {
                            boolean sameOre = p[3] == oreIndex;
                            if (!sameOre && tries > 1500) continue;
                            // Crowded regions (many players): same-ore veins may touch at the edges, where ore is sparse.
                            double need = (p[2] + vein.radius()) * (sameOre ? (tries > 1800 ? 0.75 : 1.0) : 0.8);
                            if (Math.hypot(p[0] - (cx * 16 + 8), p[1] - (cz * 16 + 8)) < need) {
                                clash = true;
                                break;
                            }
                        }
                        if (clash) continue;
                        if (chunks.add(pack(cx, cz))) {
                            placed++;
                            placedVeins.add(new double[] {cx * 16 + 8, cz * 16 + 8, vein.radius(), oreIndex});
                        }
                    }
                }
            }
            out.put(vein.name(), chunks);
        }
        // In the config's order, whichever way each was placed.
        Map<String, Set<Long>> ordered = new LinkedHashMap<>();
        for (VeinSpec vein : config.veins()) ordered.put(vein.name(), out.getOrDefault(vein.name(), new HashSet<>()));
        return ordered;
    }

    private static int nearest(double[][] centres, double x, double z) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < centres.length; i++) {
            double d = sq(x - centres[i][0]) + sq(z - centres[i][1]);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static double sq(double v) {
        return v * v;
    }
}
