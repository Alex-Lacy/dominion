package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.worldgen.StructureSpacing;
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In a Dominion world, buried treasure is commoner on the short coasts (see StructureSpacing). */
@Mixin(AbstractSpreadingStructurePlacement.class)
abstract class AbstractSpreadingStructurePlacementMixin {
    @Shadow @Final private int salt;
    @Shadow @Final private float frequency;

    @Inject(method = "frequency", at = @At("HEAD"), cancellable = true)
    private void dominion$frequency(CallbackInfoReturnable<Float> cir) {
        float f = StructureSpacing.frequency(salt, frequency);
        if (f != frequency) cir.setReturnValue(f);
    }
}
