package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.worldgen.StructureSpacing;
import java.util.Optional;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In a Dominion world, some sets are commoner (buried treasure, pillager outposts) and outposts keep a
 * shorter distance from villages, since villages are denser there (see StructureSpacing). Vanilla reads the
 * frequency field directly, so the check itself is answered here rather than frequency().
 */
@Mixin(AbstractSpreadingStructurePlacement.class)
abstract class AbstractSpreadingStructurePlacementMixin {
    @Shadow @Final private int salt;
    @Shadow @Final private float frequency;
    @Shadow @Final private AbstractSpreadingStructurePlacement.FrequencyReductionMethod frequencyReductionMethod;
    @Shadow @Final private Optional<AbstractSpreadingStructurePlacement.ExclusionZone> exclusionZone;

    @Inject(method = "frequency", at = @At("HEAD"), cancellable = true)
    private void dominion$frequency(CallbackInfoReturnable<Float> cir) {
        float f = StructureSpacing.frequency(salt, frequency);
        if (f != frequency) cir.setReturnValue(f);
    }

    @Inject(method = "applyAdditionalChunkRestrictions", at = @At("HEAD"), cancellable = true)
    private void dominion$restrictions(int chunkX, int chunkZ, long seed, CallbackInfoReturnable<Boolean> cir) {
        float f = StructureSpacing.frequency(salt, frequency);
        if (f != frequency) cir.setReturnValue(f >= 1f || frequencyReductionMethod.shouldGenerate(seed, salt, chunkX, chunkZ, f));
    }

    @Inject(method = "applyInteractionsWithOtherStructures", at = @At("HEAD"), cancellable = true)
    private void dominion$exclusion(ChunkGeneratorStructureState state, int chunkX, int chunkZ, CallbackInfoReturnable<Boolean> cir) {
        if (exclusionZone.isEmpty()) return;
        var zone = exclusionZone.get();
        int range = StructureSpacing.exclusionRange(salt, zone.chunkCount());
        if (range != zone.chunkCount()) cir.setReturnValue(!state.hasStructureChunkInRange(zone.otherSet(), chunkX, chunkZ, range));
    }
}
