package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.worldgen.StrongholdSites;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In a Dominion world, strongholds go where the planner puts them (on the continent, under a commons)
 * instead of vanilla's rings, which all fall in the ocean around a Dominion continent. Eyes of ender
 * and /locate read these positions, so they follow too.
 */
@Mixin(ChunkGeneratorStructureState.class)
abstract class ChunkGeneratorStructureStateMixin {
    @Shadow @Final private BiomeSource biomeSource;
    @Shadow @Final private long levelSeed;

    @Inject(method = "generateRingPositions", at = @At("HEAD"), cancellable = true)
    private void dominion$plannedStrongholds(Holder<StructureSet> set, ConcentricRingsStructurePlacement placement,
                                             CallbackInfoReturnable<CompletableFuture<List<ChunkPos>>> cir) {
        List<ChunkPos> planned = StrongholdSites.ringPositions(biomeSource, levelSeed, set);
        if (planned != null) cir.setReturnValue(CompletableFuture.completedFuture(planned));
    }
}
