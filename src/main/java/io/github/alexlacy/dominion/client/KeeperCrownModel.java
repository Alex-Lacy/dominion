package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.WitherRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * What makes the Keeper of the Void its own creature and not a dark wither: a crown of eight shards that turns
 * slowly above its middle head, and a heart that beats between its ribs. Drawn glowing, in the wither model's
 * own coordinates (its middle head is the 8-unit cube about the origin; the ribs hang below, +Y).
 */
public class KeeperCrownModel extends EntityModel<WitherRenderState> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper_of_the_void_crown"), "main");

    private final ModelPart crown, heart;

    public KeeperCrownModel(ModelPart root) {
        super(root);
        this.crown = root.getChild("crown");
        this.heart = root.getChild("heart");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition crown = root.addOrReplaceChild("crown", CubeListBuilder.create(), PartPose.offset(0.0f, -9.0f, 0.0f));
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            // Every other shard rides a little higher, like the points of a crown.
            crown.addOrReplaceChild("shard" + i, CubeListBuilder.create().texOffs(0, 0).addBox(-1.0f, -2.0f, -1.0f, 2.0f, 4.0f, 2.0f),
                    PartPose.offset((float) (8.5 * Math.cos(a)), (i % 2) * -1.5f, (float) (8.5 * Math.sin(a))));
        }
        root.addOrReplaceChild("heart", CubeListBuilder.create().texOffs(0, 6).addBox(-1.5f, -1.5f, -1.5f, 3.0f, 3.0f, 3.0f), PartPose.offset(0.0f, 12.0f, 0.5f));
        return LayerDefinition.create(mesh, 16, 16);
    }

    @Override
    public void setupAnim(WitherRenderState state) {
        super.setupAnim(state);
        float t = state.ageInTicks;
        crown.yRot = t * 0.04f;
        crown.y = -9.0f + Mth.sin(t * 0.07f) * 0.8f;
        // Two quick beats, then a rest.
        float beat = Math.max(0.0f, Mth.sin(t * 0.25f)) * Math.max(0.0f, Mth.sin(t * 0.0625f));
        float s = 1.0f + beat * 0.35f;
        heart.xScale = s;
        heart.yScale = s;
        heart.zScale = s;
    }
}
