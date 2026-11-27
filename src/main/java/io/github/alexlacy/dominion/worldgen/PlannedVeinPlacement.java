package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/** A structure set placement that is true exactly in the chunks the continent plan picked for one vein type. */
public record PlannedVeinPlacement(String vein) implements StructurePlacement {
    public static final MapCodec<PlannedVeinPlacement> CODEC =
            Codec.STRING.fieldOf("vein").xmap(PlannedVeinPlacement::new, PlannedVeinPlacement::vein);

    @Override
    public boolean isStructureChunk(ChunkGeneratorStructureState state, int chunkX, int chunkZ) {
        ContinentPlan plan = ActivePlan.get();
        return plan != null && plan.isVeinChunk(vein, chunkX, chunkZ);
    }

    @Override
    public MapCodec<? extends StructurePlacement> codec() {
        return CODEC;
    }
}
