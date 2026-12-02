package io.github.alexlacy.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * A token mob's eyes glow in the dark, in the colour of its home climate (TokenLooks.eyeColour), the way a
 * spider's or an enderman's do. Babies have another texture layout and go without.
 */
final class TokenEyesLayer<S extends LivingEntityRenderState, M extends EntityModel<S>> extends EyesLayer<S, M> {
    private final String token;

    TokenEyesLayer(RenderLayerParent<S, M> parent, String token) {
        super(parent);
        this.token = token;
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
        if (state.isBaby || TokenTextures.eyes(token) == null) return;
        super.submit(pose, collector, light, state, yRot, xRot);
    }

    @Override
    public RenderType renderType() {
        Identifier eyes = TokenTextures.eyes(token);
        return RenderTypes.eyes(eyes);
    }
}
