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
 * Vanilla's "continents" terrain input, replaced by the continent plan in Dominion worlds.
 * In any other world it is the vanilla noise it wraps ("fallback"), so normal worlds are unchanged.
 */
public record PlannedContinents(DensityFunction fallback) implements DensityFunction {
    public static final MapCodec<PlannedContinents> CODEC =
            DensityFunction.CODEC.fieldOf("fallback").xmap(PlannedContinents::new, PlannedContinents::fallback);

    @Override
    public DensitySampler compileSampler(CompileContext context) {
        DensitySampler vanilla = fallback.compileSampler(context);
        return new DensitySampler() {
            @Override
            public float sampleValue(SamplerContext ctx, int x, int y, int z) {
                ContinentPlan plan = ActivePlan.get();
                return plan == null ? vanilla.sampleValue(ctx, x, y, z) : (float) plan.terrainContinents(x, z);
            }

            @Override
            public void sampleVolume(SamplerContext ctx, DensityBuffer buffer, DensityVolume volume) {
                DensitySampler.sampleVolumeNaive(ctx, buffer, volume, this);
            }
        };
    }

    @Override
    public DensityFunction rewriteChildren(DfRewriteRule rule) {
        return new PlannedContinents(rule.rewrite(fallback));
    }

    @Override
    public Interval range() {
        return Interval.encapsulating(fallback.range(), Interval.of(-1.05f, 1.0f));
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
