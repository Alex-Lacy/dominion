package dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dominion.Dominion;
import dominion.claims.TerritoryPayload;
import dominion.core.BorderEdges;
import dominion.core.CellPos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/**
 * Client-only: draws territory borders near the player as a low glowing wall that fades upward, with a solid
 * line along the ground, in the owner's colour. Each side of a shared border shows its own owner's colour.
 *
 * <p>The colour says whose land it is; the wall's shape says what that means to you. Your own border is knee
 * high, a stranger's is the full wall, the land of someone you hold a treaty from is the full wall in dashes, and
 * a cell under siege stands taller with red bars through it.
 */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class BorderRenderer {
    /** Wall height above the ground, in blocks. */
    private static final float WALL = 2.5f;
    /** Width of the ground line, in blocks, just inside the owner's land. */
    private static final float LINE = 0.35f;
    /** Gap between the wall and the exact border, so two neighbours' walls don't fight. */
    private static final float INSET = 0.03f;

    /** What a stretch of border means to the player looking at it. */
    static final int STRANGER = 0, YOURS = 1, ALLY = 2, SIEGE = 3;
    private static java.util.Set<Long> sieged = java.util.Set.of();
    private static java.util.Set<String> allies = java.util.Set.of();

    static int style(TerritoryPayload t, CellPos c, TerritoryPayload.Area a) {
        if (sieged.contains(TerritoryPayload.cell(c.x(), c.z()))) return SIEGE;
        if (a == null) return STRANGER;
        if (!t.you().isEmpty() && a.owner().equals(t.you())) return YOURS;
        return allies.contains(a.owner()) ? ALLY : STRANGER;
    }

    private static Map<CellPos, TerritoryPayload.Area> cells = Map.of();
    private static TerritoryPayload seen;

    private BorderRenderer() {}

    private static void index(TerritoryPayload t) {
        Map<CellPos, TerritoryPayload.Area> m = new HashMap<>();
        for (var a : t.areas()) {
            for (int x = a.x0(); x <= a.x1(); x++) {
                for (int z = a.z0(); z <= a.z1(); z++) m.put(new CellPos(x, z), a);
            }
        }
        cells = m;
        sieged = new java.util.HashSet<>(t.sieged());
        allies = new java.util.HashSet<>(t.allies());
        seen = t;
    }

    /** Is an Iris/Oculus shader pack on? Asked by reflection, so neither is needed to build or run. */
    private static java.lang.reflect.Method shaderCheck;
    private static Object irisApi;
    private static boolean shaderLookupDone;

    static boolean shadersOn() {
        if (!shaderLookupDone) {
            shaderLookupDone = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                shaderCheck = api.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | LinkageError e) {
                shaderCheck = null;
            }
        }
        if (shaderCheck == null) return false;
        try {
            return (Boolean) shaderCheck.invoke(irisApi);
        } catch (ReflectiveOperationException | RuntimeException e) {
            shaderCheck = null;
            return false;
        }
    }

    private static final Identifier WHITE = Identifier.fromNamespaceAndPath(Dominion.MODID, "textures/misc/white.png");

    /**
     * How see-through coloured shapes are drawn: quads, each corner added with {@link #glowVertex}.
     *
     * <p>Shader packs lose the debug quads' fades. Their glowing eyes keep both colour and fade and, like the debug
     * quads, don't write depth, so water, ice and glass still show behind the shape. (Lightning and the dragon rays
     * do write depth, and some packs ignore their colour.) Eyes only show from the front: emit both windings.
     */
    static RenderType glow(boolean shaders) {
        return shaders ? RenderTypes.eyes(WHITE) : RenderTypes.debugQuads();
    }

    /**
     * Submits a border's shapes. Shader packs' water, ice and glass are thick enough to hide a border drawn before
     * them, so with shaders it is drawn after them (and so is hidden only by those in front of it).
     */
    private static void submitBorder(SubmitNodeCollector collector, PoseStack poses, SubmitNodeCollector.CustomGeometryRenderer shapes) {
        if (SHADERS && collector.order(0) instanceof SubmitNodeCollection nodes) {
            nodes.afterTerrain.submit(new CustomFeatureRenderer.Submit(poses.last().copy(), glow(true), shapes));
        } else {
            collector.submitCustomGeometry(poses, glow(SHADERS), shapes);
        }
    }

    static void glowVertex(PoseStack.Pose pose, VertexConsumer vc, boolean shaders, float x, float y, float z, int argb) {
        vc.addVertex(pose, x, y, z).setColor(argb);
        if (shaders) vc.setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    static boolean wall() {
        var style = dominion.ClientConfig.BORDER_STYLE.get();
        return style != dominion.ClientConfig.BorderStyle.PARTICLES;
    }

    static boolean particles() {
        var style = dominion.ClientConfig.BORDER_STYLE.get();
        return style == dominion.ClientConfig.BorderStyle.PARTICLES || style == dominion.ClientConfig.BorderStyle.BOTH
                || (style == dominion.ClientConfig.BorderStyle.AUTO && shadersOn());
    }

    /** Edges near the player (shared by the wall and the particles). */
    private static List<BorderEdges.Edge> edgesNear(TerritoryPayload t, double x, double z) {
        if (t != seen) index(t);
        Map<CellPos, TerritoryPayload.Area> lookup = cells;
        return BorderEdges.near(c -> {
            var a = lookup.get(c);
            return a == null ? null : a.owner();
        }, t.cellBlocks(), (int) Math.floor(x), (int) Math.floor(z), t.outlineRange());
    }

    /** Particle borders: a few puffs of coloured dust along nearby border edges each tick. */
    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        if (level == null || player == null || level.dimension() != Level.OVERWORLD || mc.isPaused()) return;
        if (level.getGameTime() % 4 != 0 || !particles()) return;
        TerritoryPayload t = ClientTerritories.latest();
        if (t.outlineRange() <= 0 || t.areas().isEmpty()) return;
        List<BorderEdges.Edge> edges = edgesNear(t, player.getX(), player.getZ());
        if (edges.isEmpty()) return;
        var rand = level.getRandom();
        int puffs = Math.min(edges.size(), 24);
        for (int n = 0; n < puffs; n++) {
            var e = edges.get(rand.nextInt(edges.size()));
            var area = cells.get(new CellPos(Math.floorDiv(e.blockX(), t.cellBlocks()), Math.floorDiv(e.blockZ(), t.cellBlocks())));
            int rgb = area == null ? 0xFFFFFF : area.rgb();
            // A besieged cell's dust is red as often as not.
            if (rand.nextBoolean() && sieged.contains(TerritoryPayload.cell(Math.floorDiv(e.blockX(), t.cellBlocks()), Math.floorDiv(e.blockZ(), t.cellBlocks())))) rgb = SIEGE_RED;
            double line = e.line() + e.inside() * (INSET + LINE / 2), along = e.along() + rand.nextDouble();
            double px = e.axis() == 0 ? line : along, pz = e.axis() == 0 ? along : line;
            double py = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, e.blockX(), e.blockZ()) + 0.1 + rand.nextDouble() * WALL;
            level.addParticle(new net.minecraft.core.particles.DustParticleOptions(rgb, 1.0f), px, py, pz, 0, 0.01, 0);
        }
    }

    /** Claim cells with F3+G: how far out they're drawn (in cells) and how far above and below the eye. */
    private static final int CELL_GRID_CELLS = 2, CELL_GRID_HALF_HEIGHT = 40;

    /** Is F3+G (chunk borders) on? Then the claim cells and claim borders show too. */
    static boolean cellGrid() {
        var mc = Minecraft.getInstance();
        return mc.debugEntries != null && mc.debugEntries.isCurrentlyEnabled(net.minecraft.client.gui.components.debug.DebugScreenEntries.CHUNK_BORDERS);
    }

    /** Half the width of an F3+G line, in blocks; and the spacing of a claim border's grid lines. */
    private static final float GRID_LINE = 0.04f;
    private static final int GRID_STEP = 4;

    /**
     * With F3+G, in the style of the chunk borders: thin lines, nothing filled in, so nothing darkens with
     * distance. A white post at every claim cell corner nearby marks the cell grid; where land changes hands (an
     * owned cell next to wilderness or someone else's), the edge gets a grid of lines every 4 blocks in the
     * owner's colour, on the owner's side.
     */
    private static void submitCellGrid(SubmitCustomGeometryEvent event, Level level, TerritoryPayload t, Vec3 cam) {
        int cb = t.cellBlocks();
        if (cb <= 0) return;
        if (t != seen) index(t);
        Map<CellPos, TerritoryPayload.Area> lookup = cells;
        float y0 = (float) Math.max(level.getMinY(), cam.y - CELL_GRID_HALF_HEIGHT), y1 = (float) Math.min(level.getMaxY(), cam.y + CELL_GRID_HALF_HEIGHT);
        int cx = Math.floorDiv((int) Math.floor(cam.x), cb), cz = Math.floorDiv((int) Math.floor(cam.z), cb);
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        poses.translate(-cam.x, -cam.y, -cam.z);
        SHADERS = shadersOn();
        int n = CELL_GRID_CELLS;
        submitBorder(event.getSubmitNodeCollector(), poses, (pose, vc) -> {
            // Cell corners: a thin white post each (two crossed strips, so it shows from any side).
            for (int i = cx - n; i <= cx + n + 1; i++) {
                for (int k = cz - n; k <= cz + n + 1; k++) {
                    float x = i * cb, z = k * cb;
                    quad(pose, vc, 0, x, z - GRID_LINE * 2, z + GRID_LINE * 2, y0, y1, 255, 255, 255, 200, 200);
                    quad(pose, vc, 1, z, x - GRID_LINE * 2, x + GRID_LINE * 2, y0, y1, 255, 255, 255, 200, 200);
                }
            }
            // Claim borders: each cell edge whose sides have different owners, lined on each owned side.
            for (int i = cx - n; i <= cx + n; i++) {
                for (int k = cz - n; k <= cz + n; k++) {
                    var here = lookup.get(new CellPos(i, k));
                    if (here == null) continue;
                    int r = (here.rgb() >> 16) & 0xFF, g = (here.rgb() >> 8) & 0xFF, b = here.rgb() & 0xFF;
                    // West, east, north, south edges: axis, the edge's line, which way is inside, the neighbour.
                    int[][] sides = {{0, i * cb, 1, i - 1, k}, {0, (i + 1) * cb, -1, i + 1, k}, {1, k * cb, 1, i, k - 1}, {1, (k + 1) * cb, -1, i, k + 1}};
                    for (int[] sd : sides) {
                        var there = lookup.get(new CellPos(sd[3], sd[4]));
                        if (there != null && there.owner().equals(here.owner())) continue;
                        float line = sd[1] + sd[2] * 0.05f;
                        float a0 = sd[0] == 0 ? k * cb : i * cb, a1 = a0 + cb;
                        for (int s2 = 0; s2 <= cb; s2 += GRID_STEP) {
                            quad(pose, vc, sd[0], line, a0 + s2 - GRID_LINE, a0 + s2 + GRID_LINE, y0, y1, r, g, b, 230, 230);
                        }
                        for (float y = (float) Math.ceil(y0 / GRID_STEP) * GRID_STEP; y <= y1; y += GRID_STEP) {
                            quad(pose, vc, sd[0], line, a0, a1, y - GRID_LINE, y + GRID_LINE, r, g, b, 230, 230);
                        }
                    }
                }
            }
        });
        poses.popPose();
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        TerritoryPayload t = ClientTerritories.latest();
        if (level != null && level.dimension() == Level.OVERWORLD && ClientTerritories.inDominion() && cellGrid()) {
            var cs = event.getLevelRenderState().cameraRenderState;
            if (cs != null && cs.pos != null) submitCellGrid(event, level, t, cs.pos);
        }
        if (!wall()) return;
        if (level == null || level.dimension() != Level.OVERWORLD || t.outlineRange() <= 0 || t.areas().isEmpty()) return;
        var camState = event.getLevelRenderState().cameraRenderState;
        if (camState == null || camState.pos == null) return;
        Vec3 cam = camState.pos;
        List<BorderEdges.Edge> edges = edgesNear(t, cam.x, cam.z);
        if (edges.isEmpty()) return;
        Map<CellPos, TerritoryPayload.Area> lookup = cells;
        int[] ground = new int[edges.size()];
        int[] rgb = new int[edges.size()];
        int[] style = new int[edges.size()];
        for (int i = 0; i < edges.size(); i++) {
            var e = edges.get(i);
            ground[i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, e.blockX(), e.blockZ());
            CellPos cell = new CellPos(Math.floorDiv(e.blockX(), t.cellBlocks()), Math.floorDiv(e.blockZ(), t.cellBlocks()));
            var area = lookup.get(cell);
            rgb[i] = area == null ? 0xFFFFFF : area.rgb();
            style[i] = style(t, cell, area);
        }
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        poses.translate(-cam.x, -cam.y, -cam.z);
        SHADERS = shadersOn();
        submitBorder(event.getSubmitNodeCollector(), poses, (pose, vc) -> {
            for (int i = 0; i < edges.size(); i++) draw(pose, vc, edges.get(i), ground[i], rgb[i], style[i]);
        });
        poses.popPose();
    }

    private static final int SIEGE_RED = 0xE62828;

    private static void draw(PoseStack.Pose pose, VertexConsumer vc, BorderEdges.Edge e, int groundY, int rgb, int style) {
        float y0 = groundY + 0.02f;
        float y1 = groundY + (style == YOURS ? 0.9f : style == SIEGE ? WALL + 1 : WALL);
        float wall = e.line() + e.inside() * INSET;
        float inner = e.line() + e.inside() * (INSET + LINE);
        if (style == STRANGER || style == YOURS) {
            int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
            // The wall: strong at the ground, fading to nothing at the top. Both windings, so it shows from either side.
            quad(pose, vc, e.axis(), wall, e.along(), e.along() + 1, y0, y1, r, g, b, 150, 0);
            // The line on the ground, just inside the owner's land.
            flat(pose, vc, e.axis(), wall, inner, e.along(), e.along() + 1, y0, r, g, b, 210);
            return;
        }
        // In quarter blocks: an ally's wall is every other quarter, a besieged cell's alternates with red.
        for (int k = 0; k < 4; k++) {
            if (style == ALLY && (k & 1) == 1) continue;
            int c = style == SIEGE && (k & 1) == 1 ? SIEGE_RED : rgb;
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            float a0 = e.along() + k / 4f, a1 = a0 + 0.25f;
            quad(pose, vc, e.axis(), wall, a0, a1, y0, y1, r, g, b, style == SIEGE ? 225 : 150, 0);
            flat(pose, vc, e.axis(), wall, inner, a0, a1, y0, r, g, b, 230);
        }
    }

    /** Is a shader pack on this frame? See glow(). */
    private static boolean SHADERS;

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, int axis, float line, float a0, float a1,
                             float y0, float y1, int r, int g, int b, int alphaLow, int alphaHigh) {
        float[][] v = {{a0, y0, alphaLow}, {a1, y0, alphaLow}, {a1, y1, alphaHigh}, {a0, y1, alphaHigh}};
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < 4; k++) {
                float[] p = v[pass == 0 ? k : 3 - k];
                float x = axis == 0 ? line : p[0], z = axis == 0 ? p[0] : line;
                glowVertex(pose, vc, SHADERS, x, p[1], z, ARGB.color((int) p[2], r, g, b));
            }
        }
    }

    private static void flat(PoseStack.Pose pose, VertexConsumer vc, int axis, float from, float to, float a0, float a1,
                             float y, int r, int g, int b, int alpha) {
        float[][] v = {{from, a0}, {from, a1}, {to, a1}, {to, a0}};
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < 4; k++) {
                float[] p = v[pass == 0 ? k : 3 - k];
                float x = axis == 0 ? p[0] : p[1], z = axis == 0 ? p[1] : p[0];
                glowVertex(pose, vc, SHADERS, x, y, z, ARGB.color(alpha, r, g, b));
            }
        }
    }
}
