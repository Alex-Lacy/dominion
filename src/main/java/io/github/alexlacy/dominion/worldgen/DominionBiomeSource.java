package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * Biomes come from the continent plan: each region is one biome, oceans follow the climate band.
 * "biomes" lists every biome the plan can return (the dominion:planned biome tag).
 */
public final class DominionBiomeSource extends BiomeSource implements BiomeResolver {
    public static final MapCodec<DominionBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Biome.LIST_CODEC.fieldOf("biomes").forGetter(s -> s.biomes)
    ).apply(i, i.stable(DominionBiomeSource::new)));

    private final HolderSet<Biome> biomes;
    private volatile Map<String, Holder<Biome>> byId;

    public DominionBiomeSource(HolderSet<Biome> biomes) {
        this.biomes = biomes;
    }

    private Map<String, Holder<Biome>> byId() {
        Map<String, Holder<Biome>> map = byId;
        if (map == null) {
            map = new HashMap<>();
            for (Holder<Biome> holder : biomes) {
                map.put(holder.getRegisteredName(), holder);
            }
            byId = map;
        }
        return map;
    }

    /** The biome for a plan biome id; the first listed biome if the id isn't in the list. */
    public Holder<Biome> holder(String id) {
        Holder<Biome> h = byId().get(id);
        return h != null ? h : biomes.get(0);
    }

    public boolean contains(String id) {
        return byId().containsKey(id);
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return biomes.stream();
    }

    @Override
    public BiomeResolver createResolver(Climate.Sampler sampler) {
        return this;
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null) {
            return biomes.get(0);
        }
        return holder(plan.biomeAt((quartX << 2) + 2, (quartZ << 2) + 2));
    }
}
