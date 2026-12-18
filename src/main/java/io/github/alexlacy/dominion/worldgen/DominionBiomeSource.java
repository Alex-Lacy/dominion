package io.github.alexlacy.dominion.worldgen;

import com.google.common.base.Suppliers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.OreHomes;
import io.github.alexlacy.dominion.planner.PlannerConfig;
import io.github.alexlacy.dominion.planner.PresetText;
import io.github.alexlacy.dominion.planner.Region;
import io.github.alexlacy.dominion.planner.Terrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;

/**
 * Biomes come from the continent plan: each region is one biome, oceans follow the climate band.
 *
 * In a world preset nothing else is needed; settings are filled from
 * config/dominion-worldgen.toml when the world is created and then saved with the world, so a world
 * keeps its settings even if the config changes later.
 */
public final class DominionBiomeSource extends BiomeSource implements BiomeResolver {
    // BiomeResolver is implemented for callers without a sampler; real generation goes through createResolver.
    public static final MapCodec<DominionBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            RegistryOps.retrieveRegistryLookup(Registries.BIOME).forGetter(s -> s.biomeLookup),
            Settings.CODEC.forGetter(s -> s.settings)
    ).apply(i, i.stable(DominionBiomeSource::new)));

    /**
     * What is saved with a world. Anything left out is filled from config/dominion-worldgen.toml when the
     * world is created; once saved, region_size and veins are stored worked out, so later config edits
     * or formula changes never move an existing world's map.
     */
    public record Settings(Optional<Integer> players, Optional<Double> worldSize, Optional<Double> landFraction,
                           Optional<Double> oreAmount, Optional<Double> veinSize, Optional<Integer> regionSize,
                           Optional<List<String>> regions, Optional<List<String>> veins, Optional<Double> veinCount,
                           Optional<Double> veinShape, Optional<String> oreHomes, Optional<Boolean> seededCaves,
                           Optional<List<String>> oresOff) {
        public static final MapCodec<Settings> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.INT.optionalFieldOf("players").forGetter(Settings::players),
                Codec.DOUBLE.optionalFieldOf("world_size").forGetter(Settings::worldSize),
                Codec.DOUBLE.optionalFieldOf("land_fraction").forGetter(Settings::landFraction),
                Codec.DOUBLE.optionalFieldOf("ore_amount").forGetter(Settings::oreAmount),
                Codec.DOUBLE.optionalFieldOf("vein_size").forGetter(Settings::veinSize),
                Codec.INT.optionalFieldOf("region_size").forGetter(Settings::regionSize),
                Codec.STRING.listOf().optionalFieldOf("regions").forGetter(Settings::regions),
                Codec.STRING.listOf().optionalFieldOf("veins").forGetter(Settings::veins),
                Codec.DOUBLE.optionalFieldOf("vein_count").forGetter(Settings::veinCount),
                Codec.DOUBLE.optionalFieldOf("vein_shape").forGetter(Settings::veinShape),
                Codec.STRING.optionalFieldOf("ore_homes").forGetter(Settings::oreHomes),
                Codec.BOOL.optionalFieldOf("seeded_caves").forGetter(Settings::seededCaves),
                Codec.STRING.listOf().optionalFieldOf("ores_off").forGetter(Settings::oresOff)
        ).apply(i, Settings::new));

        public static Settings empty() {
            return new Settings(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty());
        }

        /** Settings for the Create World screen: everything the screen sets, the rest from the config. */
        public static Settings of(int players, double worldSize, double landFraction, double oreAmount, double veinSize,
                                  double veinCount, double veinShape, OreHomes oreHomes, List<String> oresOff) {
            return new Settings(Optional.of(players), Optional.of(worldSize), Optional.of(landFraction), Optional.of(oreAmount),
                    Optional.of(veinSize), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(veinCount), Optional.of(veinShape),
                    Optional.of(oreHomes.id()), Optional.empty(), Optional.of(List.copyOf(oresOff)));
        }

        /** Fills gaps from the config and works out the planner settings. Returns the full, saved form too. */
        Resolved resolve() {
            WorldgenConfig.Inputs in = WorldgenConfig.inputs();
            int p = players.orElse(in.players());
            double ws = worldSize.orElse(in.worldSize()), lf = landFraction.orElse(in.landFraction());
            double oa = oreAmount.orElse(in.oreAmount()), vs = veinSize.orElse(in.veinSize());
            double vc = veinCount.orElse(in.veinCount()), vsh = veinShape.orElse(in.veinShape());
            try {
                var regionList = regions.map(PresetText::parseRegions).orElse(in.regions());
                // A fixed region size from the config only applies when nothing chose players or size explicitly.
                int fixed = players.isPresent() || worldSize.isPresent() ? 0 : in.regionSize();
                // A world saved with its veins but no ore-homes mode predates the setting: it keeps the ordered placement.
                OreHomes mode = oreHomes.map(OreHomes::parse).orElse(veins.isPresent() ? OreHomes.FIXED : in.oreHomes());
                // A new world's ores: the config's, plus tin with a tin mod, less any switched off. A saved world keeps
                // its vein list (worlds from before tin have none).
                List<String> off = oresOff.orElse(List.of());
                var baseVeins = io.github.alexlacy.dominion.planner.OreChoice.select(in.baseVeins(), TinOre.present(), off);
                PlannerConfig derived = new WorldgenConfig.Inputs(p, ws, lf, oa, vs, vc, vsh, fixed, regionList, baseVeins, mode).toPlanner();
                PlannerConfig config = new PlannerConfig(regionSize.orElse(derived.regionSizeBlocks()), lf, regionList,
                        veins.map(PresetText::parseVeins).orElse(derived.veins()), mode);
                // Cave patches move with the seed, except in worlds saved before that (they have veins but no flag).
                boolean seeded = seededCaves.orElse(veins.isEmpty());
                Settings full = new Settings(Optional.of(p), Optional.of(ws), Optional.of(lf), Optional.of(oa), Optional.of(vs),
                        Optional.of(config.regionSizeBlocks()), Optional.of(PresetText.formatRegions(config.regions())),
                        Optional.of(PresetText.formatVeins(config.veins())), Optional.of(vc), Optional.of(vsh), Optional.of(mode.id()),
                        Optional.of(seeded), Optional.of(List.copyOf(off)));
                return new Resolved(full, config);
            } catch (RuntimeException e) {
                Dominion.LOGGER.error("Dominion world settings are invalid ({}); using defaults", e.getMessage());
                PlannerConfig config = WorldgenConfig.Inputs.defaults().toPlanner();
                return new Resolved(new Settings(Optional.of(PlannerConfig.BASE_PLAYERS), Optional.of(1.0), Optional.of(0.55),
                        Optional.of(1.0), Optional.of(1.0), Optional.of(config.regionSizeBlocks()),
                        Optional.of(PresetText.formatRegions(config.regions())), Optional.of(PresetText.formatVeins(config.veins())),
                        Optional.of(1.0), Optional.of(1.0), Optional.of(config.oreHomes().id()), Optional.of(true), Optional.of(List.of())), config);
            }
        }
    }

    record Resolved(Settings settings, PlannerConfig config) {}

    private final HolderLookup.RegistryLookup<Biome> biomeLookup;
    private final Settings settings;
    private final PlannerConfig config;
    /** Plan biome id to biome, worked out on first use (see lookUpBiomes). */
    private final Supplier<PlanBiomes> biomes;

    /** The plan's biomes as registry entries, and plains for any id that isn't a known biome. */
    private record PlanBiomes(Map<String, Holder<Biome>> byId, Holder<Biome> fallback) {}

    public DominionBiomeSource(HolderLookup.RegistryLookup<Biome> biomeLookup, Settings settings) {
        this.biomeLookup = biomeLookup;
        Resolved r = settings.resolve();
        this.settings = r.settings();
        this.config = r.config();
        this.biomes = Suppliers.memoize(this::lookUpBiomes);
    }

    /**
     * Looks the plan's biomes up in the biome registry. Not in the constructor: since 26.x the game loads every
     * data-pack registry at the same time, so while the world preset is being read the biome registry is still
     * filling up and about half the biomes aren't in it yet. Read then, those biomes came out as plains (oceans
     * and rivers included, so villages spawned on deep ocean). By the first real use, loading has finished.
     */
    private PlanBiomes lookUpBiomes() {
        Map<String, Holder<Biome>> byId = new HashMap<>();
        for (String id : ContinentPlan.possibleBiomes(config)) {
            Optional<? extends Holder<Biome>> h = biomeLookup.get(ResourceKey.create(Registries.BIOME, Identifier.parse(id)));
            if (h.isPresent()) {
                byId.put(id, h.get());
            } else {
                Dominion.LOGGER.warn("Dominion world settings name unknown biome {}; plains used there", id);
            }
        }
        return new PlanBiomes(Map.copyOf(byId), biomeLookup.getOrThrow(Biomes.PLAINS));
    }

    /** The same biome registry with new settings, for the Create World screen. */
    public DominionBiomeSource withSettings(Settings newSettings) {
        return new DominionBiomeSource(biomeLookup, newSettings);
    }

    public Settings settings() {
        return settings;
    }

    public PlannerConfig config() {
        return config;
    }

    public int players() {
        return settings.players().orElse(PlannerConfig.BASE_PLAYERS);
    }

    /** The biome for a plan biome id; plains if the id isn't a known biome. */
    public Holder<Biome> holder(String id) {
        PlanBiomes b = biomes.get();
        return b.byId().getOrDefault(id, b.fallback());
    }

    public boolean contains(String id) {
        return biomes.get().byId().containsKey(id);
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        PlanBiomes b = biomes.get();
        return Stream.concat(Stream.of(b.fallback()), b.byId().values().stream()).distinct();
    }

    @Override
    public BiomeResolver createResolver(Climate.Sampler sampler) {
        return (qx, qy, qz) -> biome(sampler, qx, qy, qz);
    }

    /** Without the terrain sampler: surface biomes only (used where no sampler exists). */
    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null) {
            return biomes.get().fallback();
        }
        return holder(plan.biomeAt((quartX << 2) + 2, (quartZ << 2) + 2));
    }

    /** Rivers where vanilla's terrain carves a valley, cave biomes underground, the plan's biome everywhere else. */
    public Holder<Biome> biome(Climate.Sampler sampler, int qx, int qy, int qz) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null) {
            return biomes.get().fallback();
        }
        String id = biomeId(plan, sampler.sample(qx, qy, qz), qx, qy, qz, settings.seededCaves().orElse(true));
        return holder(id);
    }

    /**
     * The 0..1 cave patch value at a point. With a seed the pattern is shifted by an offset from it, so lush and
     * dripstone pockets sit in different places in each world; without one (worlds saved before seeded caves) it
     * is the old fixed pattern.
     */
    public static double cavePatch(double x, int y, double z, @org.jspecify.annotations.Nullable Long seed) {
        if (seed != null) {
            long h = seed * 0x9E3779B97F4A7C15L;
            h ^= h >>> 31;
            h *= 0xBF58476D1CE4E5B9L;
            h ^= h >>> 29;
            // Whole periods of nothing in particular: anywhere in a 100,000-block square.
            x += Math.floorMod(h, 100_000L);
            z += Math.floorMod(h >>> 20, 100_000L);
        }
        return 0.5 + 0.5 * Math.sin(x * 0.011 + Math.sin(z * 0.017) * 2.1) * Math.cos(z * 0.013 + y * 0.05);
    }

    static String biomeId(ContinentPlan plan, Climate.TargetPoint p, int qx, int qy, int qz, boolean seededCaves) {
        double x = (qx << 2) + 2, z = (qz << 2) + 2;
        int y = qy << 2;
        // Under the guaranteed ancient city: deep dark, so the city's biome check passes whatever the depth, even
        // where its edge reaches under the coast.
        int[] city = plan.ancientCity();
        if (city != null && y < -16) {
            double cx = x - city[0], cz = z - city[1];
            if (cx * cx + cz * cz <= (double) ContinentPlan.CITY_DEEP_DARK_RADIUS * ContinentPlan.CITY_DEEP_DARK_RADIUS) return "minecraft:deep_dark";
        }
        String surface = plan.biomeAt(x, z);
        if (plan.landness(x, z) <= 0) {
            return surface;
        }
        Region region = plan.regionAt(x, z);
        double depth = Climate.unquantizeCoord(p.depth());
        double patch = cavePatch(x, y, z, seededCaves ? plan.seed() : null);
        String cave = ContinentPlan.caveBiome(region, y, depth, patch);
        if (cave != null) {
            return cave;
        }
        double weirdness = Math.abs(Climate.unquantizeCoord(p.weirdness()));
        boolean valley = weirdness < 0.05;
        boolean riverTerrain = region.terrain() != Terrain.PEAKS && region.terrain() != Terrain.WETLAND;
        if (valley && riverTerrain && depth < 0.25 && !surface.contains("beach") && !surface.contains("shore")) {
            return ContinentPlan.riverFor(region.band());
        }
        return surface;
    }
}
