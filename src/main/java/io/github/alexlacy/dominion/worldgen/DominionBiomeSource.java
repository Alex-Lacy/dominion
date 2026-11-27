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
 * In a world preset only "preset" is needed ("default" or "test"); the rest is filled from
 * config/dominion-worldgen.toml when the world is created and then saved with the world, so a world
 * keeps its settings even if the config changes later.
 */
public final class DominionBiomeSource extends BiomeSource implements BiomeResolver {
    // BiomeResolver is implemented for callers without a sampler; real generation goes through createResolver.
    public static final MapCodec<DominionBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            RegistryOps.retrieveRegistryLookup(Registries.BIOME).forGetter(s -> s.biomeLookup),
            Codec.STRING.optionalFieldOf("preset", "default").forGetter(s -> s.preset),
            Codec.INT.optionalFieldOf("region_size").forGetter(s -> Optional.of(s.config.regionSizeBlocks())),
            Codec.DOUBLE.optionalFieldOf("land_fraction").forGetter(s -> Optional.of(s.config.landFractionOfBorder())),
            Codec.STRING.listOf().optionalFieldOf("regions").forGetter(s -> Optional.of(PresetText.formatRegions(s.config.regions()))),
            Codec.STRING.listOf().optionalFieldOf("veins").forGetter(s -> Optional.of(PresetText.formatVeins(s.config.veins())))
    ).apply(i, i.stable(DominionBiomeSource::new)));

    private final HolderLookup.RegistryLookup<Biome> biomeLookup;
    private final String preset;
    private final PlannerConfig config;
    private final Map<String, Holder<Biome>> byId = new HashMap<>();
    private final Holder<Biome> fallback;

    public DominionBiomeSource(HolderLookup.RegistryLookup<Biome> biomeLookup, String preset, Optional<Integer> regionSize,
                               Optional<Double> landFraction, Optional<List<String>> regions, Optional<List<String>> veins) {
        this.biomeLookup = biomeLookup;
        this.preset = preset;
        this.config = resolve(preset, regionSize, landFraction, regions, veins);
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

    private static PlannerConfig resolve(String preset, Optional<Integer> regionSize, Optional<Double> landFraction,
                                         Optional<List<String>> regions, Optional<List<String>> veins) {
        PlannerConfig base = WorldgenConfig.forPreset(preset);
        try {
            return new PlannerConfig(regionSize.orElse(base.regionSizeBlocks()), landFraction.orElse(base.landFractionOfBorder()),
                    regions.map(PresetText::parseRegions).orElse(base.regions()), veins.map(PresetText::parseVeins).orElse(base.veins()));
        } catch (RuntimeException e) {
            Dominion.LOGGER.error("Dominion world settings are invalid ({}); using the {} preset", e.getMessage(), preset);
            return base;
        }
    }

    public PlannerConfig config() {
        return config;
    }

    public String preset() {
        return preset;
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
