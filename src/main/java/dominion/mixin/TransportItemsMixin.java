package dominion.mixin;

import java.util.Set;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Copper golems keep to the land they were built on: containers on anyone else's land, or in the wild, aren't targets. */
@Mixin(TransportItemsBetweenContainers.class)
abstract class TransportItemsMixin {
    @Inject(method = "isTargetValidToPick", at = @At("HEAD"), cancellable = true)
    private void dominion$ownLand(PathfinderMob mob, Level level, BlockEntity be, Set<GlobalPos> visited, Set<GlobalPos> unreachable, AABB area,
                                  CallbackInfoReturnable<TransportItemsBetweenContainers.TransportItemTarget> cir) {
        if (!dominion.claims.LandAccess.copperGolemMayUse(mob, be.getBlockPos())) cir.setReturnValue(null);
    }
}
