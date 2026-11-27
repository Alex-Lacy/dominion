package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.PlannerConfig;
import io.github.alexlacy.dominion.planner.PresetText;
import io.github.alexlacy.dominion.planner.Region;
import io.github.alexlacy.dominion.planner.Terrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
                           Optional<Double> veinShape) {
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
                Codec.DOUBLE.optionalFieldOf("vein_shape").forGetter(Settings::veinShape)
        ).apply(i, Settings::new));

        public static Settings empty() {
            return new Settings(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        /** Settings for the Create World screen: everything the screen sets, the rest from the config. */
        public static Settings of(int players, double worldSize, double landFraction, double oreAmount, double veinSize,
                                  double veinCount, double veinShape) {
            return new Settings(Optional.of(players), Optional.of(worldSize), Optional.of(landFraction), Optional.of(oreAmount),
                    Optional.of(veinSize), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(veinCount), Optional.of(veinShape));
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
                PlannerConfig derived = new WorldgenConfig.Inputs(p, ws, lf, oa, vs, vc, vsh, fixed, regionList, in.baseVeins()).toPlanner();
                PlannerConfig config = new PlannerConfig(regionSize.orElse(derived.regionSizeBlocks()), lf, regionList,
                        veins.map(PresetText::parseVeins).orElse(derived.veins()));
                Settings full = new Settings(Optional.of(p), Optional.of(ws), Optional.of(lf), Optional.of(oa), Optional.of(vs),
                        Optional.of(config.regionSizeBlocks()), Optional.of(PresetText.formatRegions(config.regions())),
                        Optional.of(PresetText.formatVeins(config.veins())), Optional.of(vc), Optional.of(vsh));
                return new Resolved(full, config);
            } catch (RuntimeException e) {
                Dominion.LOGGER.error("Dominion world settings are invalid ({}); using defaults", e.getMessage());
                PlannerConfig config = WorldgenConfig.Inputs.defaults().toPlanner();
                return new Resolved(new Settings(Optional.of(PlannerConfig.BASE_PLAYERS), Optional.of(1.0), Optional.of(0.55),
                        Optional.of(1.0), Optional.of(1.0), Optional.of(config.regionSizeBlocks()),
                        Optional.of(PresetText.formatRegions(config.regions())), Optional.of(PresetText.formatVeins(config.veins())),
                        Optional.of(1.0), Optional.of(1.0)), config);
            }
        }
    }

    record Resolved(Settings settings, PlannerConfig config) {}

    private final HolderLookup.RegistryLookup<Biome> biomeLookup;
    private final Settings settings;
    private final PlannerConfig config;
    private final Map<String, Holder<Biome>> byId = new HashMap<>();
    private final Holder<Biome> fallback;

    public DominionBiomeSource(HolderLookup.RegistryLookup<Biome> biomeLookup, Settings settings) {
        this.biomeLookup = biomeLookup;
        Resolved r = settings.resolve();
        this.settings = r.settings();
        this.config = r.config();
        this.fallback = biomeLookup.getOrThrow(Biomes.PLAINS);
        for (String id : ContinentPlan.possibleBiomes(config)) {
            Optional<? extends Holder<Biome>> h = biomeLookup.get(ResourceKey.create(Registries.BIOME, Identifier.parse(id)));
            if (h.isPresent()) {
                byId.put(id, h.get());
            } else {
                Dominion.LOGGER.warn("Dominion world settings name unknown biome {}; plains used there", id);
            }
        }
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
        return byId.getOrDefault(id, fallback);
    }

    public boolean contains(String id) {
        return byId.containsKey(id);
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(Stream.of(fallback), byId.values().stream()).distinct();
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
            return fallback;
        }
        return holder(plan.biomeAt((quartX << 2) + 2, (quartZ << 2) + 2));
    }

    /** Rivers where vanilla's terrain carves a valley, cave biomes underground, the plan's biome everywhere else. */
    public Holder<Biome> biome(Climate.Sampler sampler, int qx, int qy, int qz) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null) {
            return fallback;
        }
        String id = biomeId(plan, sampler.sample(qx, qy, qz), qx, qy, qz);
        return holder(id);
    }

    static String biomeId(ContinentPlan plan, Climate.TargetPoint p, int qx, int qy, int qz) {
        double x = (qx << 2) + 2, z = (qz << 2) + 2;
        String surface = plan.biomeAt(x, z);
        if (plan.landness(x, z) <= 0) {
            return surface;
        }
        Region region = plan.regionAt(x, z);
        double depth = Climate.unquantizeCoord(p.depth());
        int y = qy << 2;
        double patch = 0.5 + 0.5 * Math.sin(x * 0.011 + Math.sin(z * 0.017) * 2.1) * Math.cos(z * 0.013 + y * 0.05);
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
