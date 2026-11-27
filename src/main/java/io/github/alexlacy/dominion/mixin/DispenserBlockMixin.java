package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispensers facing into someone else's land do nothing (no lava, water, fire or TNT poured over the
 * border). Droppers only hand items over, so they are left alone.
 */
@Mixin(DispenserBlock.class)
abstract class DispenserBlockMixin {
    @Inject(method = "dispenseFrom", at = @At("HEAD"), cancellable = true)
    private void dominion$notAcross(ServerLevel level, BlockState state, BlockPos pos, CallbackInfo ci) {
        if (!BorderRules.mayAffect(level, pos, pos.relative(state.getValue(DispenserBlock.FACING)))) ci.cancel();
    }
}
