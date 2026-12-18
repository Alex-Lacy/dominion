package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.OreEconomy;
import io.github.alexlacy.dominion.planner.VeinSpec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/** One ore vein, started only in chunks the continent plan picked (see PlannedVeinPlacement). */
public final class OreVeinStructure extends Structure {
    public static final MapCodec<OreVeinStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            Codec.STRING.fieldOf("vein").forGetter(s -> s.vein)
    ).apply(i, OreVeinStructure::new));

    private final String vein;

    public OreVeinStructure(StructureSettings settings, String vein) {
        super(settings);
        this.vein = vein;
    }

    /** Where a planned vein actually goes in this world, after moving it down under low ground. */
    public static OreVeinPiece.Shape shapeIn(net.minecraft.server.level.ServerLevel level, ContinentPlan plan, String vein, int chunkX, int chunkZ) {
        VeinSpec spec = spec(plan, vein);
        int mx = chunkX * 16 + 8, mz = chunkZ * 16 + 8;
        var source = level.getChunkSource();
        return place(source.getGenerator(), level, source.randomState(), plan, vein, spec, mx, mz);
    }

    /**
     * Where a vein goes: its preferred depth, moved down under low ground, then nudged up or down (at most 24
     * blocks, 48 with random or listed ore homes) out of big noise caves, so a vein isn't lost inside a deep dark or lush cave, and
     * kept above the guaranteed ancient city's roof when in its reach. Same answer for the structure and for the
     * commands, since it depends only on the generator and the plan.
     */
    static OreVeinPiece.Shape place(net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor height,
                                    net.minecraft.world.level.levelgen.RandomState random, ContinentPlan plan, String vein, VeinSpec spec, int mx, int mz) {
        int lowest = lowestGround(generator, height, random, mx, mz, spec.radius());
        OreVeinPiece.Shape s = OreVeinPiece.Shape.of(vein, spec, mx, mz, plan.seed(), lowest);
        // In reach of the guaranteed ancient city, the vein's bottom stays above the city's roof, or the city would
        // carve its stone away (a few blocks up for shallow ores; deep ones only in tiny worlds with no other room).
        // Under low ground it's squashed to fit between the roof and its cover, and made richer to keep its ore.
        boolean overCity = plan.overAncientCity(s.x(), s.z(), s.radius());
        int roof = ContinentPlan.CITY_ROOF;
        if (overCity) {
            int room = lowest - OreVeinPiece.Shape.COVER - roof;
            int hh = s.halfHeight();
            double peak = s.peak();
            if (2 * hh > room && room >= 6) {
                hh = room / 2;
                peak = Math.min(OreEconomy.MAX_CORE_DENSITY, OreEconomy.density(spec.oreBlocks(), spec.radius(), hh, spec.width()));
            }
            if (s.y() - hh < roof || hh != s.halfHeight()) {
                s = new OreVeinPiece.Shape(s.vein(), s.x(), Math.max(s.y(), roof + hh), s.z(), s.radius(), hh, s.width(), s.angle(), s.salt(), peak);
            }
        }
        int hh = s.halfHeight();
        int lo = OreVeinPiece.Shape.FLOOR + hh, hi = lowest - OreVeinPiece.Shape.COVER - hh;
        if (overCity) lo = Math.max(lo, roof + hh);
        if (hi < lo) return s;
        // Columns along and across the vein's footprint, as the noise stage leaves them (caves and aquifers included).
        java.util.List<net.minecraft.world.level.NoiseColumn> columns = new java.util.ArrayList<>();
        double c = Math.cos(s.angle()), n = Math.sin(s.angle());
        for (double u : new double[] {-0.6, -0.3, 0, 0.3, 0.6}) {
            for (double w : new double[] {-0.5, 0, 0.5}) {
                double along = u * s.radius(), across = w * s.width() * s.radius();
                int x = (int) Math.round(s.x() + along * c - across * n), z = (int) Math.round(s.z() + along * n + across * c);
                columns.add(generator.getBaseColumn(x, z, height, random));
            }
        }
        int bestY = s.y();
        double best = -1;
        // Worlds with the vein solver (random or listed ore homes) look twice as far (48 blocks): its spread-out
        // sites land in cave-riddled ground more often. Ordered worlds keep 24, so their veins never move.
        int steps = plan.config().oreHomes().solver() ? 12 : 6;
        for (int step = 0; step <= steps; step++) {
            for (int sign : step == 0 ? new int[] {1} : new int[] {1, -1}) {
                int y = s.y() + sign * step * 4;
                if (y < lo || y > hi) continue;
                double solid = solidShare(columns, y - hh, y + hh);
                if (solid > best + 0.05) {
                    best = solid;
                    bestY = y;
                }
                if (best >= 0.85) {
                    return new OreVeinPiece.Shape(s.vein(), s.x(), bestY, s.z(), s.radius(), hh, s.width(), s.angle(), s.salt(), s.peak());
                }
            }
        }
        return new OreVeinPiece.Shape(s.vein(), s.x(), bestY, s.z(), s.radius(), hh, s.width(), s.angle(), s.salt(), s.peak());
    }

    private static double solidShare(java.util.List<net.minecraft.world.level.NoiseColumn> columns, int minY, int maxY) {
        int solid = 0, all = 0;
        for (var column : columns) {
            for (int y = minY; y <= maxY; y += 2) {
                var state = column.getBlock(y);
                all++;
                if (!state.isAir() && state.getFluidState().isEmpty()) solid++;
            }
        }
        return all == 0 ? 0 : solid / (double) all;
    }

    public static VeinSpec spec(ContinentPlan plan, String vein) {
        return plan.config().veins().stream().filter(v -> v.name().equals(vein)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown vein " + vein));
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ContinentPlan plan = ActivePlan.get();
        ChunkPos chunk = context.chunkPos();
        if (plan == null || !plan.isVeinChunk(vein, chunk.x(), chunk.z())) {
            return Optional.empty();
        }
        VeinSpec spec = spec(plan, vein);
        int mx = chunk.getMiddleBlockX(), mz = chunk.getMiddleBlockZ();
        OreVeinPiece.Shape shape = place(context.chunkGenerator(), context.heightAccessor(), context.randomState(), plan, vein, spec, mx, mz);
        BlockPos center = new BlockPos(shape.x(), shape.y(), shape.z());
        return Optional.of(new GenerationStub(center, builder -> builder.addPiece(new OreVeinPiece(shape))));
    }

    /** Lowest ground (including sea and river beds) over a vein's footprint, sampled on a grid. */
    public static int lowestGround(net.minecraft.world.level.chunk.ChunkGenerator generator, net.minecraft.world.level.LevelHeightAccessor height,
                                   net.minecraft.world.level.levelgen.RandomState random, int x, int z, int radius) {
        int lowest = Integer.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx += Math.max(6, radius / 8)) {
            for (int dz = -radius; dz <= radius; dz += Math.max(6, radius / 8)) {
                int h = generator.getBaseHeight(x + dx, z + dz, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
                lowest = Math.min(lowest, h);
            }
        }
        return lowest;
    }

    @Override
    public StructureType<?> type() {
        return VeinStructures.ORE_VEIN.get();
    }
}
