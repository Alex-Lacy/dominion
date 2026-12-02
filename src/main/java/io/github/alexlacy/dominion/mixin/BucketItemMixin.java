package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Water and lava poured from a bucket (by a player or a dispenser) into the wilderness dry up like placed blocks,
 * and a bucket can't wash a natural plant away there. emptyContents can call itself for the space in front of
 * the clicked block, so what each call found at its position is kept on a small stack.
 */
@Mixin(BucketItem.class)
abstract class BucketItemMixin {
    private static final ThreadLocal<java.util.ArrayDeque<Boolean>> WAS_LIQUID = ThreadLocal.withInitial(java.util.ArrayDeque::new);

    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true)
    private void dominion$beforeEmpty(@Nullable LivingEntity user, Level level, BlockPos pos, @Nullable BlockHitResult hit, @Nullable ItemStack container,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (!level.isClientSide() && !BorderRules.bucketMayEmpty(level, pos)) {
            cir.setReturnValue(false);
            return;
        }
        WAS_LIQUID.get().push(level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock);
    }

    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("RETURN"))
    private void dominion$afterEmpty(@Nullable LivingEntity user, Level level, BlockPos pos, @Nullable BlockHitResult hit, @Nullable ItemStack container,
                                     CallbackInfoReturnable<Boolean> cir) {
        Boolean was = WAS_LIQUID.get().poll();
        if (was != null && cir.getReturnValueZ() && !level.isClientSide()) BorderRules.bucketEmptied(user, level, pos, was);
    }
}
