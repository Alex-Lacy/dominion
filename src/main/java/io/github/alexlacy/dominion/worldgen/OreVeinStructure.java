package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.planner.ContinentPlan;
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
        int lowest = lowestGround(source.getGenerator(), level, source.randomState(), mx, mz, spec.radius());
        return OreVeinPiece.Shape.of(vein, spec, mx, mz, plan.seed(), lowest);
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
        int lowest = lowestGround(context.chunkGenerator(), context.heightAccessor(), context.randomState(), mx, mz, spec.radius());
        OreVeinPiece.Shape shape = OreVeinPiece.Shape.of(vein, spec, mx, mz, plan.seed(), lowest);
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
