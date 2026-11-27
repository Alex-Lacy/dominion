package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hoppers don't push into containers in someone else's land. (Pulling is always from the block above,
 * which is in the same claim cell, so it can't cross a border.)
 */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @Inject(method = "ejectItems", at = @At("HEAD"), cancellable = true)
    private static void dominion$notAcross(Level level, BlockPos pos, HopperBlockEntity hopper, CallbackInfoReturnable<Boolean> cir) {
        if (!BorderRules.mayAffect(level, pos, pos.relative(hopper.getBlockState().getValue(HopperBlock.FACING)))) cir.setReturnValue(false);
    }
}
