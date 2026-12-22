package dominion.client;

import dominion.Dominion;
import dominion.mobs.keepers.KeeperOfTheSea;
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
 * The Keeper of the Sea: a white whale in the build of a sperm whale. A huge blunt head a third of its length, a
 * narrow toothed jaw slung under it, a low hump for a dorsal fin, a tail in two joints with broad flukes, old
 * harpoons still standing in its back, and swept two-jointed pectoral fins that serve as wings: it flies.
 * Built small (77 units nose to fluke) and scaled up by the renderer. Front is -Z.
 * Texture: 256 x 128 (tools/gen-keeper-texture.py, which lists the same boxes).
 */
public class KeeperOfTheSeaModel extends EntityModel<LivingEntityRenderState> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper_of_the_sea"), "main");

    private final ModelPart body, head, jaw, tail, tailTip, fluke, leftFin, leftFinTip, rightFin, rightFinTip;

    public KeeperOfTheSeaModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.head = body.getChild("head");
        this.jaw = head.getChild("jaw");
        this.tail = body.getChild("tail");
        this.tailTip = tail.getChild("tail_tip");
        this.fluke = tailTip.getChild("fluke");
        this.leftFin = body.getChild("left_fin");
        this.leftFinTip = leftFin.getChild("left_fin_tip");
        this.rightFin = body.getChild("right_fin");
        this.rightFinTip = rightFin.getChild("right_fin_tip");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(0, 0).addBox(-8.0f, -7.0f, -12.0f, 16.0f, 14.0f, 24.0f), PartPose.offset(0.0f, 17.0f, 0.0f));
        PartDefinition head = body.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(80, 0).addBox(-8.0f, -8.0f, -20.0f, 16.0f, 15.0f, 20.0f), PartPose.offset(0.0f, -1.0f, -12.0f));
        head.addOrReplaceChild("nose",
                CubeListBuilder.create().texOffs(152, 0).addBox(-7.0f, -7.0f, -3.0f, 14.0f, 12.0f, 3.0f), PartPose.offset(0.0f, 0.0f, -20.0f));
        PartDefinition jaw = head.addOrReplaceChild("jaw",
                CubeListBuilder.create().texOffs(186, 0).addBox(-3.0f, 0.0f, -16.0f, 6.0f, 3.0f, 16.0f), PartPose.offset(0.0f, 7.0f, -2.0f));
        jaw.addOrReplaceChild("teeth",
                CubeListBuilder.create().texOffs(190, 22).addBox(-2.5f, -1.0f, -15.0f, 5.0f, 1.0f, 12.0f), PartPose.ZERO);
        body.addOrReplaceChild("hump",
                CubeListBuilder.create().texOffs(0, 40).addBox(-1.5f, -3.0f, -4.0f, 3.0f, 3.0f, 8.0f), PartPose.offset(0.0f, -7.0f, 6.0f));
        // Harpoons from hunts it outlived.
        body.addOrReplaceChild("harpoon_left",
                CubeListBuilder.create().texOffs(228, 40).addBox(-0.5f, -9.0f, -0.5f, 1.0f, 9.0f, 1.0f), PartPose.offsetAndRotation(4.0f, -6.5f, -5.0f, -0.35f, 0.0f, 0.45f));
        body.addOrReplaceChild("harpoon_right",
                CubeListBuilder.create().texOffs(228, 40).addBox(-0.5f, -9.0f, -0.5f, 1.0f, 9.0f, 1.0f), PartPose.offsetAndRotation(-3.0f, -6.5f, 4.0f, 0.3f, 0.0f, -0.55f));
        PartDefinition tail = body.addOrReplaceChild("tail",
                CubeListBuilder.create().texOffs(24, 40).addBox(-6.0f, -5.0f, 0.0f, 12.0f, 10.0f, 10.0f), PartPose.offset(0.0f, -1.0f, 12.0f));
        PartDefinition tailTip = tail.addOrReplaceChild("tail_tip",
                CubeListBuilder.create().texOffs(70, 40).addBox(-3.5f, -3.5f, 0.0f, 7.0f, 7.0f, 8.0f), PartPose.offset(0.0f, 0.0f, 10.0f));
        tailTip.addOrReplaceChild("fluke",
                CubeListBuilder.create()
                        .texOffs(0, 64).addBox(-1.5f, -1.5f, -0.05f, 3.0f, 3.0f, 6.0f)
                        .texOffs(24, 64).addBox(1.25f, -1.35f, -0.1f, 4.0f, 3.0f, 9.0f)
                        .texOffs(50, 64).addBox(5.0f, -1.0f, 1.0f, 4.0f, 2.0f, 10.0f)
                        .texOffs(80, 64).addBox(8.75f, -0.85f, 3.0f, 3.0f, 2.0f, 7.0f)
                        .texOffs(102, 64).addBox(11.5f, -0.5f, 5.5f, 3.0f, 1.0f, 5.0f)
                        .texOffs(120, 64).addBox(14.25f, -0.35f, 8.0f, 2.0f, 1.0f, 4.0f).mirror()
                        .texOffs(24, 64).addBox(-5.25f, -1.35f, -0.1f, 4.0f, 3.0f, 9.0f)
                        .texOffs(50, 64).addBox(-9.0f, -1.0f, 1.0f, 4.0f, 2.0f, 10.0f)
                        .texOffs(80, 64).addBox(-11.75f, -0.85f, 3.0f, 3.0f, 2.0f, 7.0f)
                        .texOffs(102, 64).addBox(-14.5f, -0.5f, 5.5f, 3.0f, 1.0f, 5.0f)
                        .texOffs(120, 64).addBox(-16.25f, -0.35f, 8.0f, 2.0f, 1.0f, 4.0f),
                PartPose.offset(0.0f, 0.0f, 8.0f));
        PartDefinition leftFin = body.addOrReplaceChild("left_fin",
                CubeListBuilder.create()
                        .texOffs(0, 84).addBox(-0.05f, -0.5f, -5.5f, 4.0f, 1.0f, 10.0f)
                        .texOffs(30, 84).addBox(3.6f, -2.0f, -4.5f, 7.0f, 4.0f, 11.0f),
                PartPose.offset(8.0f, 4.5f, -6.0f));
        leftFin.addOrReplaceChild("left_fin_tip",
                CubeListBuilder.create()
                        .texOffs(68, 84).addBox(-1.5f, -1.5f, -5.0f, 14.0f, 3.0f, 11.0f)
                        .texOffs(120, 84).addBox(12.25f, -1.0f, -3.0f, 5.0f, 2.0f, 7.0f)
                        .texOffs(146, 84).addBox(17.0f, -0.5f, -2.0f, 2.0f, 1.0f, 5.0f),
                PartPose.offsetAndRotation(9.75f, 0.0f, 2.0f, 0.0f, -1.05f, 0.0f));
        PartDefinition rightFin = body.addOrReplaceChild("right_fin",
                CubeListBuilder.create().mirror()
                        .texOffs(0, 84).addBox(-3.95f, -0.5f, -5.5f, 4.0f, 1.0f, 10.0f)
                        .texOffs(30, 84).addBox(-10.6f, -2.0f, -4.5f, 7.0f, 4.0f, 11.0f),
                PartPose.offset(-8.0f, 4.5f, -6.0f));
        rightFin.addOrReplaceChild("right_fin_tip",
                CubeListBuilder.create().mirror()
                        .texOffs(68, 84).addBox(-12.5f, -1.5f, -5.0f, 14.0f, 3.0f, 11.0f)
                        .texOffs(120, 84).addBox(-17.25f, -1.0f, -3.0f, 5.0f, 2.0f, 7.0f)
                        .texOffs(146, 84).addBox(-19.0f, -0.5f, -2.0f, 2.0f, 1.0f, 5.0f),
                PartPose.offsetAndRotation(-9.75f, 0.0f, 2.0f, 0.0f, 1.05f, 0.0f));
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
        tailTip.xRot = Mth.sin(t * beat - 0.35f) * (flying ? 0.08f : 0.18f);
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
        body.zRot = 0.0f;
        if (!(state instanceof KeeperRenderers.SeaState sea)) return;
        // Each attack's pose is laid over the swimming, eased in over half a second from the pose before it.
        float in = Mth.clamp(sea.actionTime / 10.0f, 0.0f, 1.0f);
        in = in * in * (3.0f - 2.0f * in);
        float[] now = pose(sea.action), was = pose(sea.lastAction);
        float[] p = new float[now.length];
        for (int i = 0; i < p.length; i++) p[i] = was[i] + (now[i] - was[i]) * in;
        body.xRot += p[BODY_PITCH];
        body.zRot += p[BODY_ROLL];
        head.xRot += p[HEAD];
        jaw.xRot = Math.max(jaw.xRot, p[JAW]);
        tail.xRot += p[TAIL];
        tailTip.xRot += p[TAIL];
        fluke.xRot += p[FLUKE];
        // Fins: tucked down against the body, and (in the wallow) thrashing fast and out of step.
        float thrashLeft = Mth.sin(t * 0.9f) * p[THRASH], thrashRight = Mth.sin(t * 0.9f + 1.9f) * p[THRASH];
        leftFin.zRot += p[TUCK] + thrashLeft;
        rightFin.zRot -= p[TUCK] + thrashRight;
        leftFinTip.zRot += thrashLeft * 0.6f;
        rightFinTip.zRot -= thrashRight * 0.6f;
        // The song shakes its open jaw; the slam snaps the raised flukes down and back.
        if (sea.action == KeeperOfTheSea.SONG) jaw.xRot += Mth.sin(t * 1.3f) * 0.05f * in;
        if (sea.action == KeeperOfTheSea.FLUKE) fluke.xRot += Mth.sin(t * 0.5f) * 0.12f * in;
    }

    private static final int BODY_PITCH = 0, BODY_ROLL = 1, HEAD = 2, JAW = 3, TAIL = 4, FLUKE = 5, TUCK = 6, THRASH = 7;
    private static final float[] REST = new float[8];

    /**
     * How far each attack bends the whale from its swimming shape, in radians. Positive pitch is nose down,
     * positive tail and fluke lift them, positive jaw opens it, positive tuck folds the fins down to its sides.
     */
    static float[] pose(int action) {
        return switch (action) {
            // Flukes raised: the tail arches up and over, ready to come down.
            case KeeperOfTheSea.FLUKE -> new float[] {0.12f, 0, 0, 0, 0.5f, 0.7f, 0.2f, 0};
            // The song: head lifted, jaw dropped wide.
            case KeeperOfTheSea.SONG -> new float[] {-0.1f, 0, -0.12f, 0.75f, 0, 0, 0, 0};
            // The swallow: jaw as far as it goes, head reaching.
            case KeeperOfTheSea.SWALLOW -> new float[] {0, 0, -0.08f, 1.0f, 0, 0, 0.15f, 0};
            // The breach (the server stands it on its tail): fins flung wide, tail curled under, mouth agape.
            case KeeperOfTheSea.BREACH -> new float[] {0, 0, -0.1f, 0.35f, -0.3f, -0.25f, -0.35f, 0};
            // The wallow: rolled on its side, fins thrashing, tail limp.
            case KeeperOfTheSea.WALLOW -> new float[] {0, 1.35f, 0.08f, 0.2f, -0.15f, -0.2f, 0, 0.7f};
            // The dive: flukes thrown high the way a whale sounds, fins tucked. Nose down comes from the server's
            // pitch as it sinks (it reaches the model since beta.54), so the pose adds none of its own.
            case KeeperOfTheSea.SOUND, KeeperOfTheSea.TRANSITION -> new float[] {0, 0, 0.1f, 0, 0.35f, 0.5f, 0.8f, 0};
            default -> REST;
        };
    }
}
