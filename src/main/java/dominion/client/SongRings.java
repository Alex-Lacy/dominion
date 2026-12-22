package dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dominion.Dominion;
import dominion.mobs.keepers.SongRingPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/**
 * Client-only: draws the rings of the Keeper of the Sea's song. The server says when a ring is released
 * (SongRingPayload) and the ring is grown here, every frame, by game time. It is drawn in the particles' pass,
 * after the water, so the sea behind a ring doesn't wash over it.
 *
 * <p>A ring is a low wall of sound standing on the water at its leading edge, which is where it hurts. The wall
 * is cut into bars whose heights follow a wave, like a voice drawn on paper, and the wave runs round the ring as
 * it travels. Each ring of a song has more waves round it than the one before: three notes, rising. Every bar is
 * pale, with a cap the colour of the whale's eyes, and stands on a white line on the water. Behind the edge lies
 * the spent wake, flat on the water and fading: plain from above, next to nothing from a boat, so it can't be
 * taken for something that still hits. Everything thins out close to the eye, so a ring passing through the
 * player is a breath of mist rather than a white screen.
 */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class SongRings {
    private SongRings() {}

    /** Bars round a ring. */
    private static final int BARS = 96;
    /** Waves round the ring, for the first ring of a song, the second and so on. */
    private static final int[] LOBES = {5, 8, 12, 16};
    /** Ticks a ring takes to sink away once it has reached as far as it goes. */
    private static final float FADE = 4;
    /** The water's top face is this far below the sea level the keeper counts from. */
    private static final float WATER_TOP = -1f / 9f;
    /** Width of the white line under the wall, and how far each bar stands in from its neighbours (a share of its width). */
    private static final float FOOT = 0.6f, INSET = 0.12f;
    private static final int WHITE = 0xFAFAF6, PALE = 0xE4ECEC, CAP = 0x78E2DE;

    private static final float[] COS = new float[BARS + 1], SIN = new float[BARS + 1];

    static {
        for (int i = 0; i <= BARS; i++) {
            COS[i] = (float) Math.cos(i * Math.PI * 2 / BARS);
            SIN[i] = (float) Math.sin(i * Math.PI * 2 / BARS);
        }
    }

    private record Ring(double x, double y, double z, int index, float reach, float speed, long born) {}

    private static final List<Ring> RINGS = new ArrayList<>();
    /** Game time now, with the part of a tick, as of the frame being drawn. */
    private static double now;

    /** A ring has left the keeper (from the network, on the client's main thread). */
    public static void add(SongRingPayload msg) {
        var level = Minecraft.getInstance().level;
        if (level == null || msg.speed() <= 0 || msg.reach() <= 0) return;
        if (RINGS.size() >= 32) RINGS.remove(0);
        RINGS.add(new Ring(msg.x(), msg.y(), msg.z(), Math.max(0, msg.index()), msg.reach(), msg.speed(), level.getGameTime()));
    }

    /**
     * Each frame, once the game has gathered what it will draw: the game's clock, rings that are over are dropped,
     * and the rest are handed to the particles' pass. That pass is drawn after the water. Geometry submitted with
     * the world's other features is drawn before it, and the water then washes over whatever lies in front of it.
     */
    @SubscribeEvent
    static void time(ExtractLevelRenderStateEvent event) {
        now = (double) event.getLevel().getGameTime() + event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        // Done with, or from another world (whose clock is elsewhere).
        RINGS.removeIf(r -> now - r.born() < -1 || now - r.born() >= r.reach() / r.speed() + FADE);
        if (RINGS.isEmpty()) {
            waited = 0;
            return;
        }
        if (!withParticles) waited++;
        event.getRenderState().particlesRenderState.add(new Frame(List.copyOf(RINGS), now));
    }

    /** Whether the particles' pass has ever asked for the rings, and the frames it has been offered them without asking. */
    private static boolean withParticles;
    private static int waited;

    /** The rings of one frame, as the particles' pass takes them. */
    private record Frame(List<Ring> rings, double time) implements ParticleGroupRenderState {
        @Override
        public void submit(SubmitNodeCollector collector, CameraRenderState camera) {
            withParticles = true;
            if (camera.pos != null) submitAll(collector, new PoseStack(), camera.pos, rings, time);
        }
    }

    /** Only if the particles' pass never takes the rings: with the world's other features, as the claim borders are. */
    @SubscribeEvent
    static void submit(SubmitCustomGeometryEvent event) {
        if (withParticles || waited < 5 || RINGS.isEmpty()) return;
        var camState = event.getLevelRenderState().cameraRenderState;
        if (camState == null || camState.pos == null) return;
        submitAll(event.getSubmitNodeCollector(), event.getPoseStack(), camState.pos, List.copyOf(RINGS), now);
    }

    private static void submitAll(SubmitNodeCollector collector, PoseStack poses, Vec3 cam, List<Ring> rings, double time) {
        // As the claim borders do: shader packs skip the debug render type, so with one on, the dragon rays' (triangles).
        boolean triangles = BorderRenderer.shadersOn();
        var type = triangles ? RenderTypes.dragonRays() : RenderTypes.debugQuads();
        for (Ring ring : rings) {
            float age = (float) (time - ring.born());
            float travel = ring.reach() / ring.speed();
            if (age <= 0 || age >= travel + FADE) continue;
            poses.pushPose();
            poses.translate(ring.x() - cam.x, ring.y() + WATER_TOP - cam.y, ring.z() - cam.z);
            float eyeX = (float) (cam.x - ring.x()), eyeZ = (float) (cam.z - ring.z());
            collector.submitCustomGeometry(poses, type, (pose, vc) -> draw(pose, vc, ring, age, travel, eyeX, eyeZ, triangles));
            poses.popPose();
        }
    }

    /** Height of bar i of a ring, in blocks, in quarter-block steps: a slow wave and a quicker one that rides on it. */
    static float height(int index, int i, float age) {
        int lobes = LOBES[index % LOBES.length];
        double th = i * Math.PI * 2 / BARS;
        double v = 0.5 + 0.5 * Math.sin(lobes * th + age * 0.45);
        double w = 0.5 + 0.5 * Math.sin((2 * lobes + 3) * th - age * 0.7);
        double h = 0.5 + 1.1 * v * v + 0.4 * w * v;
        return (float) (Math.floor(h * 4 + 0.5) / 4);
    }

    /** Coordinates are blocks from the ring's centre, with y = 0 at the water's top face. */
    private static void draw(PoseStack.Pose pose, VertexConsumer vc, Ring ring, float age, float travel, float eyeX, float eyeZ, boolean triangles) {
        float r = Math.min(age * ring.speed(), ring.reach());
        // It swells out of the whale over its first two ticks; at its full reach it stops, sinks and fades.
        float sink = age <= travel ? 1 : 1 - (age - travel) / FADE;
        float live = Math.min(1, age / 2) * sink;
        Quad q = new Quad(pose, vc, eyeX, eyeZ, live, triangles);
        for (int i = 0; i < BARS; i++) { // the spent wake
            q.flat(i, r - 5.0f, r - FOOT, 0.03f, PALE, 0, 70);
            q.flat(i, r - 8.3f, r - 8.0f, 0.03f, PALE, 70, 70);
            q.flat(i, r - 12.2f, r - 12.0f, 0.03f, PALE, 40, 40);
        }
        for (int i = 0; i < BARS; i++) { // the edge that hurts
            float h = height(ring.index(), i, age) * sink;
            q.flat(i, r - FOOT, r, 0.04f, WHITE, 240, 240);
            q.wall(i, r, 0.04f, h, PALE, 170, 70);
            q.wall(i, r, h, h + 0.2f, CAP, 240, 240);
        }
    }

    /** Emits quads (or, for the shader packs' pipeline, each as two triangles, both ways round). */
    private static final class Quad {
        private static final int[] QUAD = {0, 1, 2, 3}, TRIS = {0, 1, 2, 0, 2, 3, 3, 2, 1, 3, 1, 0};
        private final PoseStack.Pose pose;
        private final VertexConsumer vc;
        private final float eyeX, eyeZ, live;
        private final boolean triangles;
        private final float[] x = new float[4], y = new float[4], z = new float[4];
        private final int[] alpha = new int[4];

        Quad(PoseStack.Pose pose, VertexConsumer vc, float eyeX, float eyeZ, float live, boolean triangles) {
            this.pose = pose;
            this.vc = vc;
            this.eyeX = eyeX;
            this.eyeZ = eyeZ;
            this.live = live;
            this.triangles = triangles;
        }

        /** A strip of bar i's slice lying on the water, from r0 out to r1. */
        void flat(int i, float r0, float r1, float y, int rgb, int a0, int a1) {
            if (r1 <= 0) return;
            r0 = Math.max(r0, 0);
            set(0, COS[i] * r0, y, SIN[i] * r0, a0);
            set(1, COS[i + 1] * r0, y, SIN[i + 1] * r0, a0);
            set(2, COS[i + 1] * r1, y, SIN[i + 1] * r1, a1);
            set(3, COS[i] * r1, y, SIN[i] * r1, a1);
            emit(rgb);
        }

        /** Bar i's upright face at radius r, from y0 up to y1, a little narrower than its slice. */
        void wall(int i, float r, float y0, float y1, int rgb, int a0, int a1) {
            float c0 = COS[i], s0 = SIN[i], c1 = COS[i + 1], s1 = SIN[i + 1];
            float cm = (c0 + c1) / 2, sm = (s0 + s1) / 2;
            c0 += (cm - c0) * INSET;
            s0 += (sm - s0) * INSET;
            c1 += (cm - c1) * INSET;
            s1 += (sm - s1) * INSET;
            set(0, c0 * r, y0, s0 * r, a0);
            set(1, c1 * r, y0, s1 * r, a0);
            set(2, c1 * r, y1, s1 * r, a1);
            set(3, c0 * r, y1, s0 * r, a1);
            emit(rgb);
        }

        /** Close to the eye it thins to an eighth, so a ring passing through the player doesn't white out the screen. */
        private void set(int k, float px, float py, float pz, int a) {
            float dx = px - eyeX, dz = pz - eyeZ;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            float near = 0.12f + 0.88f * Math.max(0, Math.min(1, (d - 2) / 7));
            x[k] = px;
            y[k] = py;
            z[k] = pz;
            alpha[k] = (int) (a * live * near);
        }

        private void emit(int rgb) {
            int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
            for (int k : triangles ? TRIS : QUAD) vc.addVertex(pose, x[k], y[k], z[k]).setColor(r, g, b, alpha[k]);
        }
    }
}
