package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * Vanilla's "erosion" terrain input (low = mountains, high = flat), set per region in Dominion worlds
 * with 30% of the vanilla noise kept for texture. In any other world it is the vanilla noise ("fallback").
 */
public record PlannedErosion(DensityFunction fallback) implements DensityFunction {
    public static final MapCodec<PlannedErosion> CODEC =
            DensityFunction.CODEC.fieldOf("fallback").xmap(PlannedErosion::new, PlannedErosion::fallback);

    @Override
    public DensitySampler compileSampler(CompileContext context) {
        DensitySampler vanilla = fallback.compileSampler(context);
        return new DensitySampler() {
            @Override
            public float sampleValue(SamplerContext ctx, int x, int y, int z) {
                ContinentPlan plan = ActivePlan.get();
                return plan == null ? vanilla.sampleValue(ctx, x, y, z) : (float) Math.max(-1.0, Math.min(1.0, plan.terrainErosion(x, z) + 0.3 * vanilla.sampleValue(ctx, x, y, z)));
            }

            @Override
            public void sampleVolume(SamplerContext ctx, DensityBuffer buffer, DensityVolume volume) {
                DensitySampler.sampleVolumeNaive(ctx, buffer, volume, this);
            }
        };
    }

    @Override
    public DensityFunction rewriteChildren(DfRewriteRule rule) {
        return new PlannedErosion(rule.rewrite(fallback));
    }

    @Override
    public Interval range() {
        return Interval.encapsulating(fallback.range(), Interval.of(-1.0f, 1.0f));
    }

    @Override
    public int domainAxes() {
        return AXIS_X | AXIS_Z;
    }

    @Override
    public MapCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
