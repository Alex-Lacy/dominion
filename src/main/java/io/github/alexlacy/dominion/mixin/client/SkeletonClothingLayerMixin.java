package io.github.alexlacy.dominion.mixin.client;

import io.github.alexlacy.dominion.client.TokenMobRenderers;
import io.github.alexlacy.dominion.client.TokenTextures;
import net.minecraft.client.renderer.entity.layers.SkeletonClothingLayer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** A stray token's rags and a bogged token's moss are recoloured like the rest of it. */
@Mixin(SkeletonClothingLayer.class)
abstract class SkeletonClothingLayerMixin {
    @ModifyArgs(require = 0, method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/SkeletonRenderState;FF)V",
            at = @At(value = "INVOKE", target = "coloredCutoutModelCopyLayerRender(Lnet/minecraft/client/model/Model;Lnet/minecraft/resources/Identifier;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;II)V"))
    private void dominion$tokenClothing(Args args) {
        if (args.get(5) instanceof TokenMobRenderers.Clothed s) {
            Identifier own = TokenTextures.outer(s.token());
            if (own != null) args.set(1, own);
        }
    }
}
