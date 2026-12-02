package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.mobs.keepers.SoundingBoots;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sounding Boots: bedrock (dominion:sounding_passable) has no collision for a player wearing them. Movement,
 * standing, the client's push-out of solid blocks and the server's movement checks all ask this same method
 * with the player's own collision context, so client and server agree and nobody rubber-bands.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateBaseMixin {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void dominion$soundingBoots(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        // The wearer first: shapes are cached at bootstrap with an entity-less context, before tags are bound.
        if (context instanceof EntityCollisionContext entityContext
                && SoundingBoots.wearing(entityContext.getEntity())
                && ((BlockBehaviour.BlockStateBase) (Object) this).is(SoundingBoots.PASSABLE)) {
            cir.setReturnValue(Shapes.empty());
        }
    }
}
