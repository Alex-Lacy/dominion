package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fire neither burns nor spreads into someone else's land, and burns no natural block in the wilderness.
 * The ticking fire's position is remembered for the length of its tick; burning a neighbour (checkBurnOut)
 * and lighting a block further out (getIgniteOdds) both ask the border rules about it.
 */
@Mixin(FireBlock.class)
abstract class FireBlockMixin {
    @Inject(method = "tick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V",
            at = @At("HEAD"))
    private void dominion$tickStart(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        BorderRules.FIRE_SOURCE.set(pos.immutable());
    }

    @Inject(method = "tick(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V",
            at = @At("RETURN"))
    private void dominion$tickEnd(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        BorderRules.FIRE_SOURCE.remove();
    }

    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void dominion$noBurnAcross(Level level, BlockPos pos, int chance, RandomSource random, int age, Direction face, CallbackInfo ci) {
        if (!BorderRules.fireMayBurn(level, pos)) ci.cancel();
    }

    @Inject(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I", at = @At("HEAD"), cancellable = true)
    private void dominion$noSpreadAcross(LevelReader level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (!BorderRules.fireMayIgnite(level, pos)) cir.setReturnValue(0);
    }
}
