package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.worldgen.StructureSpacing;
import java.util.Optional;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In a Dominion world, some structure sets use denser spacing (see StructureSpacing). Generation, /locate
 * and explorer maps all go through spacing(), separation() and getPotentialStructureChunk, so all three
 * are answered from the same numbers; the placement maths is vanilla's. The guaranteed ancient city takes its
 * spread cell's attempt the same way (StructureSpacing.cityChunk).
 */
@Mixin(RandomSpreadStructurePlacement.class)
abstract class RandomSpreadStructurePlacementMixin extends AbstractSpreadingStructurePlacement {
    @Shadow public abstract RandomSpreadType spreadType();

    private RandomSpreadStructurePlacementMixin() {
        super(null, null, 0f, 0, Optional.empty());
    }

    @Inject(method = "spacing", at = @At("HEAD"), cancellable = true)
    private void dominion$spacing(CallbackInfoReturnable<Integer> cir) {
        int[] d = StructureSpacing.forSalt(this.salt());
        if (d != null) cir.setReturnValue(d[0]);
    }

    @Inject(method = "separation", at = @At("HEAD"), cancellable = true)
    private void dominion$separation(CallbackInfoReturnable<Integer> cir) {
        int[] d = StructureSpacing.forSalt(this.salt());
        if (d != null) cir.setReturnValue(d[1]);
    }

    @Inject(method = "getPotentialStructureChunk", at = @At("HEAD"), cancellable = true)
    private void dominion$potential(long seed, int chunkX, int chunkZ, CallbackInfoReturnable<ChunkPos> cir) {
        int[] d = StructureSpacing.forSalt(this.salt());
        ChunkPos city = StructureSpacing.cityChunk(this.salt(), chunkX, chunkZ, d != null ? d[0] : ((RandomSpreadStructurePlacement) (Object) this).spacing());
        if (city != null) {
            cir.setReturnValue(city);
            return;
        }
        if (d == null) return;
        int spacing = d[0], separation = d[1];
        int cx = Math.floorDiv(chunkX, spacing), cz = Math.floorDiv(chunkZ, spacing);
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureWithSalt(seed, cx, cz, this.salt());
        int range = spacing - separation;
        int ox = spreadType().evaluate(random, range), oz = spreadType().evaluate(random, range);
        cir.setReturnValue(new ChunkPos(cx * spacing + ox, cz * spacing + oz));
    }
}
