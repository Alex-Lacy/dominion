package io.github.alexlacy.dominion.mixin.client;

import io.github.alexlacy.dominion.client.TokenMobRenderers;
import io.github.alexlacy.dominion.client.TokenTextures;
import net.minecraft.client.renderer.entity.layers.DrownedOuterLayer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** A drowned token's outer layer (clothes and seaweed) is recoloured like the rest of it. */
@Mixin(DrownedOuterLayer.class)
abstract class DrownedOuterLayerMixin {
    @ModifyArgs(require = 0, method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ZombieRenderState;FF)V",
            at = @At(value = "INVOKE", target = "coloredCutoutModelCopyLayerRender(Lnet/minecraft/client/model/Model;Lnet/minecraft/resources/Identifier;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;II)V"))
    private void dominion$tokenOuterLayer(Args args) {
        if (args.get(5) instanceof TokenMobRenderers.TokenDrownedState s) {
            Identifier own = s.isBaby ? TokenTextures.outerBaby(s.token) : TokenTextures.outer(s.token);
            if (own != null) args.set(1, own);
        }
    }
}
