package dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dominion.Dominion;
import dominion.mobs.keepers.SongRingPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** A low pearl crest carrying a stepped sound wave around its rim. */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class SongRings {
    private static final Identifier LIP = Identifier.fromNamespaceAndPath(Dominion.MODID, "textures/entity/song_crest.png");
    private static final Map<ClientLevel, List<SongRingPayload>> active = new WeakHashMap<>();
    private static final ContextKey<List<Pulse>> PULSES =
            new ContextKey<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "song_pulses"));
    private record Pulse(Vec3 centre, float age) {}

    private SongRings() {}

    public static void receive(SongRingPayload ring) {
        var level = Minecraft.getInstance().level;
        if (level != null) active.computeIfAbsent(level, ignored -> new ArrayList<>()).add(ring);
    }

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        var rings = active.get(event.getLevel());
        if (rings == null || rings.isEmpty()) return;
        long now = event.getLevel().getGameTime();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        List<Pulse> pulses = new ArrayList<>();
        for (var it = rings.iterator(); it.hasNext();) {
            var ring = it.next();
            float age = (now - ring.released()) + partial;
            if (age >= 22) it.remove();
            else if (age > 0) pulses.add(new Pulse(ring.centre(), age));
        }
        event.getRenderState().setRenderData(PULSES, pulses);
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        var state = event.getLevelRenderState();
        var pulses = state.getRenderData(PULSES);
        if (pulses == null || pulses.isEmpty()) return;
        Vec3 cam = state.cameraRenderState.pos;
        PoseStack poses = event.getPoseStack();
        boolean shaders = BorderRenderer.shadersOn();
        for (Pulse pulse : pulses) {
            Vec3 c = pulse.centre();
            poses.pushPose();
            // Source water ends one ninth of a block below sea level.
            poses.translate(c.x - cam.x, c.y - cam.y - 1.0 / 9, c.z - cam.z);
            float r = Math.min(40, pulse.age() * 2);
            float fade = Math.min(1, Math.min(pulse.age(), (22 - pulse.age()) / 2));
            // Keep the thin leading edge out of the sea's translucent pass.
            event.getSubmitNodeCollector().submitCustomGeometry(poses, RenderTypes.entityCutout(LIP, false),
                    (pose, vertices) -> drawLip(pose, vertices, r, fade));
            BorderRenderer.submitGlow(event.getSubmitNodeCollector(), poses, shaders, (pose, vertices) ->
                    new Crest(pose, vertices, shaders, pulse.age()).draw(r, shaders ? fade * OVER_WATER : fade));
            poses.popPose();
        }
    }

    /** With shaders the wash is drawn over the sea, not under it: this much fainter looks the same. */
    private static final float OVER_WATER = .4f;
    private static final int SEGMENTS = 192;
    private static final double STEP = 2 * Math.PI / SEGMENTS;
    private static final float[] X = new float[SEGMENTS + 1], Z = new float[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            X[i] = (float) Math.cos(i * STEP);
            Z[i] = (float) Math.sin(i * STEP);
        }
    }

    /** Narrow the opaque band as the wash fades in place at the limit of the strike. */
    private static void drawLip(PoseStack.Pose pose, VertexConsumer vertices, float r, float fade) {
        float outer = r - .09f;
        if (outer <= 0) return;
        float inner = Math.max(0, outer - .29f * fade);
        float height = .19f + .20f * fade;
        for (int i = 0; i < SEGMENTS; i++) {
            float u = (i % 4) * .25f;
            lipVertex(pose, vertices, i, outer, .19f, u, 0);
            lipVertex(pose, vertices, i, inner, height, u, 1);
            lipVertex(pose, vertices, i + 1, inner, height, u + .25f, 1);
            lipVertex(pose, vertices, i + 1, outer, .19f, u + .25f, 0);
        }
    }

    private static void lipVertex(PoseStack.Pose pose, VertexConsumer vertices, int i, float r, float y, float u, float v) {
        vertices.addVertex(pose, X[i] * r, y, Z[i] * r).setColor(0xFFFFFFFF).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    private record Crest(PoseStack.Pose pose, VertexConsumer vertices, boolean shaders, float age) {
        private static final int PEARL = 0xE6FFFA, ICE = 0x97EEFF, BLUE = 0x38BAD6;

        void draw(float r, float fade) {
            for (int i = 0; i < SEGMENTS; i++) {
                double a = i * STEP;
                double note = .5 + .5 * Math.cos(12 * a - age * .36);
                float wave = (float) (note * note * (.72 + .28 * Math.cos(5 * a + age * .24)));
                float h = .54f + .07f * Math.round(5 * wave);

                // Sloping back and a short wash, broken by a faint echo on the water.
                strip(i, r - .38f, .39f, r - 1.15f, .06f, ICE, 160, 64, fade);
                strip(i, r - 1.15f, .06f, r - 2 - wave * 2, .06f, BLUE, 96, 0, fade);
                if (i % 4 != 0) strip(i, r - 1.66f, .075f, r - 1.8f, .075f, ICE, 100, 42, fade);

                // The front starts at the damage radius. Even the highest note stays below boat eye height.
                strip(i, r, .045f, r - .09f, .19f, BLUE, 74, 190, fade);
                strip(i, r - .38f, .39f, r - .38f, h, ICE, 144, 12, fade);
                if (h > .72f) strip(i, r - .38f, h + .04f, r - .38f, h + .10f, PEARL, 148, 122, fade);
            }
        }

        private void strip(int i, float outer, float y, float inner, float top, int rgb, int from, int to, float fade) {
            if (outer <= 0) return;
            inner = Math.max(0, inner);
            int low = (int) (from * fade) << 24 | rgb;
            int high = (int) (to * fade) << 24 | rgb;
            vertex(i, outer, y, low);
            vertex(i, inner, top, high);
            vertex(i + 1, inner, top, high);
            vertex(i + 1, outer, y, low);
            if (shaders) {
                vertex(i + 1, outer, y, low);
                vertex(i + 1, inner, top, high);
                vertex(i, inner, top, high);
                vertex(i, outer, y, low);
            }
        }

        private void vertex(int i, float radius, float y, int color) {
            BorderRenderer.glowVertex(pose, vertices, shaders, X[i] * radius, y, Z[i] * radius, color);
        }
    }
}
