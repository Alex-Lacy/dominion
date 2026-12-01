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
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * The Keeper of the Sea: a whale's body, head and jaw, a tail with broad flukes, and long two-jointed
 * pectoral fins that serve as wings. Built small (72 units nose to fluke) and scaled up by the renderer.
 * Front is -Z. Texture: 256 x 128 (tools/gen-keeper-texture.py).
 */
public class KeeperOfTheSeaModel extends EntityModel<LivingEntityRenderState> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper_of_the_sea"), "main");

    private final ModelPart body, head, jaw, tail, fluke, leftFin, leftFinTip, rightFin, rightFinTip;

    public KeeperOfTheSeaModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.head = body.getChild("head");
        this.jaw = head.getChild("jaw");
        this.tail = body.getChild("tail");
        this.fluke = tail.getChild("fluke");
        this.leftFin = body.getChild("left_fin");
        this.leftFinTip = leftFin.getChild("left_fin_tip");
        this.rightFin = body.getChild("right_fin");
        this.rightFinTip = rightFin.getChild("right_fin_tip");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(0, 0).addBox(-8.0f, -7.0f, -16.0f, 16.0f, 14.0f, 32.0f), PartPose.offset(0.0f, 17.0f, 0.0f));
        PartDefinition head = body.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(96, 0).addBox(-7.0f, -6.0f, -14.0f, 14.0f, 12.0f, 14.0f), PartPose.offset(0.0f, 0.0f, -16.0f));
        head.addOrReplaceChild("jaw",
                CubeListBuilder.create().texOffs(152, 0).addBox(-6.0f, 0.0f, -12.0f, 12.0f, 4.0f, 12.0f), PartPose.offset(0.0f, 3.0f, -1.0f));
        body.addOrReplaceChild("dorsal",
                CubeListBuilder.create().texOffs(200, 0).addBox(-1.0f, -4.0f, -3.0f, 2.0f, 4.0f, 6.0f), PartPose.offset(0.0f, -7.0f, 6.0f));
        PartDefinition tail = body.addOrReplaceChild("tail",
                CubeListBuilder.create().texOffs(96, 26).addBox(-5.0f, -4.0f, 0.0f, 10.0f, 8.0f, 16.0f), PartPose.offset(0.0f, -1.0f, 16.0f));
        tail.addOrReplaceChild("fluke",
                CubeListBuilder.create().texOffs(0, 46).addBox(-14.0f, -1.0f, 0.0f, 28.0f, 2.0f, 10.0f), PartPose.offset(0.0f, 0.0f, 16.0f));
        PartDefinition leftFin = body.addOrReplaceChild("left_fin",
                CubeListBuilder.create().texOffs(76, 50).addBox(0.0f, -0.5f, -5.0f, 14.0f, 1.0f, 10.0f), PartPose.offset(8.0f, 3.0f, -6.0f));
        leftFin.addOrReplaceChild("left_fin_tip",
                CubeListBuilder.create().texOffs(124, 50).addBox(0.0f, -0.5f, -4.0f, 18.0f, 1.0f, 8.0f), PartPose.offset(14.0f, 0.0f, 1.0f));
        PartDefinition rightFin = body.addOrReplaceChild("right_fin",
                CubeListBuilder.create().texOffs(76, 50).mirror().addBox(-14.0f, -0.5f, -5.0f, 14.0f, 1.0f, 10.0f), PartPose.offset(-8.0f, 3.0f, -6.0f));
        rightFin.addOrReplaceChild("right_fin_tip",
                CubeListBuilder.create().texOffs(124, 50).mirror().addBox(-18.0f, -0.5f, -4.0f, 18.0f, 1.0f, 8.0f), PartPose.offset(-14.0f, 0.0f, 1.0f));
        return LayerDefinition.create(mesh, 256, 128);
    }

    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);
        float t = state.ageInTicks;
        // Slow swimming beats underwater; long wing beats in the air.
        boolean flying = !state.isInWater;
        float beat = flying ? 0.16f : 0.09f;
        float sweep = flying ? 0.55f : 0.12f;
        tail.xRot = Mth.sin(t * beat) * (flying ? 0.08f : 0.16f);
        fluke.xRot = Mth.sin(t * beat - 0.7f) * (flying ? 0.12f : 0.28f);
        float wing = Mth.cos(t * beat) * sweep;
        // Fins rest drooping a little and lift with each beat; the tips trail the bases.
        leftFin.zRot = 0.2f + wing;
        rightFin.zRot = -0.2f - wing;
        float tip = Mth.cos(t * beat - 0.9f) * sweep * 0.7f;
        leftFinTip.zRot = tip;
        rightFinTip.zRot = -tip;
        // The jaw hangs open a crack now and then.
        jaw.xRot = Math.max(0.0f, Mth.sin(t * 0.03f)) * 0.18f;
        head.xRot = 0.0f;
        body.xRot = 0.0f;
    }
}
