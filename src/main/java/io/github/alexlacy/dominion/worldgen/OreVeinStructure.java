package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.DefaultPreset;
import io.github.alexlacy.dominion.planner.VeinSpec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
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

    public static VeinSpec spec(String vein) {
        return DefaultPreset.VEINS.stream().filter(v -> v.name().equals(vein)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown vein " + vein));
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ContinentPlan plan = ActivePlan.get();
        ChunkPos chunk = context.chunkPos();
        if (plan == null || !plan.isVeinChunk(vein, chunk.x(), chunk.z())) {
            return Optional.empty();
        }
        VeinSpec spec = spec(vein);
        OreVeinPiece.Shape shape = OreVeinPiece.Shape.of(vein, spec, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), plan.seed());
        BlockPos center = new BlockPos(shape.x(), shape.y(), shape.z());
        return Optional.of(new GenerationStub(center, builder -> builder.addPiece(new OreVeinPiece(shape))));
    }

    @Override
    public StructureType<?> type() {
        return VeinStructures.ORE_VEIN.get();
    }
}
