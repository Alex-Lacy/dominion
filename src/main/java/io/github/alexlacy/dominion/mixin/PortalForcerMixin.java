package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.BlockUtil;
import net.minecraft.world.level.portal.PortalForcer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A new exit portal never opens in someone else's land: the search for a spot skips claimed blocks
 * (canPortalReplaceBlock), and if the target itself is someone else's land no portal is built and the
 * traveller stays where they are. Existing portals still link as usual.
 */
@Mixin(PortalForcer.class)
abstract class PortalForcerMixin {
    @Shadow @Final protected ServerLevel level;

    @Inject(method = "createPortal", at = @At("HEAD"), cancellable = true)
    private void dominion$notInOthersLand(BlockPos pos, Direction.Axis axis, CallbackInfoReturnable<Optional<BlockUtil.FoundRectangle>> cir) {
        if (!BorderRules.portalMayOpen(level, pos)) {
            BorderRules.portalRefused();
            cir.setReturnValue(Optional.empty());
        }
    }

    @Inject(method = "canPortalReplaceBlock", at = @At("RETURN"), cancellable = true)
    private void dominion$skipOthersLand(BlockPos.MutableBlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !BorderRules.portalMayOpen(level, pos)) cir.setReturnValue(false);
    }
}
