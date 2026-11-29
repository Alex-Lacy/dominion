package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Water and lava stop at the edge of someone else's land, and can't wash out natural blocks in the wilderness (no event exists for fluid spread). */
@Mixin(FlowingFluid.class)
abstract class FlowingFluidMixin {
    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
    private void dominion$stopAtBorder(LevelAccessor level, BlockPos pos, BlockState state, Direction direction, FluidState fluid, CallbackInfo ci) {
        if (!BorderRules.mayAffect(level, pos.relative(direction.getOpposite()), pos)) {
            ci.cancel();
            return;
        }
        // In the wilderness natural blocks can't be broken, so water can't wash them out either (crops, flowers).
        if (level instanceof net.minecraft.server.level.ServerLevel sl && !state.isAir() && state.getFluidState().isEmpty()
                && io.github.alexlacy.dominion.Territory.wildernessRules(sl) && !io.github.alexlacy.dominion.Territory.isClaimed(pos)
                && !io.github.alexlacy.dominion.claims.Wilderness.of(sl).isPlaced(pos)) {
            ci.cancel();
        }
    }
}
