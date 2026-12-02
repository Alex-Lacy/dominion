package io.github.alexlacy.dominion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.claims.TerritoryPayload;
import io.github.alexlacy.dominion.core.BorderEdges;
import io.github.alexlacy.dominion.core.CellPos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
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

    static boolean wall() {
        var style = io.github.alexlacy.dominion.ClientConfig.BORDER_STYLE.get();
        return style != io.github.alexlacy.dominion.ClientConfig.BorderStyle.PARTICLES;
    }

    static boolean particles() {
        var style = io.github.alexlacy.dominion.ClientConfig.BORDER_STYLE.get();
        return style == io.github.alexlacy.dominion.ClientConfig.BorderStyle.PARTICLES || style == io.github.alexlacy.dominion.ClientConfig.BorderStyle.BOTH
                || (style == io.github.alexlacy.dominion.ClientConfig.BorderStyle.AUTO && shadersOn());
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

    /** Cell borders with F3+G: how far out they're drawn (in cells) and how far above and below the eye. */
    private static final int CELL_GRID_CELLS = 2, CELL_GRID_HALF_HEIGHT = 40;

    /** Is F3+G (chunk borders) on? Then the claim cells' borders show too, as dark see-through walls. */
    static boolean cellGrid() {
        var mc = Minecraft.getInstance();
        return mc.debugEntries != null && mc.debugEntries.isCurrentlyEnabled(net.minecraft.client.gui.components.debug.DebugScreenEntries.CHUNK_BORDERS);
    }

    /** The claim cell grid around the camera, with F3+G: a dark see-through wall on every cell edge nearby. */
    private static void submitCellGrid(SubmitCustomGeometryEvent event, Level level, TerritoryPayload t, Vec3 cam) {
        int cb = t.cellBlocks();
        if (cb <= 0) return;
        double reach = CELL_GRID_CELLS * cb;
        float y0 = (float) Math.max(level.getMinY(), cam.y - CELL_GRID_HALF_HEIGHT), y1 = (float) Math.min(level.getMaxY(), cam.y + CELL_GRID_HALF_HEIGHT);
        int kx0 = (int) Math.floor((cam.x - reach) / cb) + 1, kx1 = (int) Math.floor((cam.x + reach) / cb);
        int kz0 = (int) Math.floor((cam.z - reach) / cb) + 1, kz1 = (int) Math.floor((cam.z + reach) / cb);
        float xa = (float) (Math.floor((cam.x - reach) / cb) * cb), xb = (float) ((Math.floor((cam.x + reach) / cb) + 1) * cb);
        float za = (float) (Math.floor((cam.z - reach) / cb) * cb), zb = (float) ((Math.floor((cam.z + reach) / cb) + 1) * cb);
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        poses.translate(-cam.x, -cam.y, -cam.z);
        boolean shaders = shadersOn();
        TRIANGLES = shaders;
        var type = shaders ? RenderTypes.dragonRays() : RenderTypes.debugQuads();
        event.getSubmitNodeCollector().submitCustomGeometry(poses, type, (pose, vc) -> {
            // Walls across x (lines of constant x), then across z; dark, about a third opaque, the same top to bottom.
            for (int k = kx0; k <= kx1; k++) quad(pose, vc, 0, k * cb, za, zb, y0, y1, 10, 10, 14, 90, 90);
            for (int k = kz0; k <= kz1; k++) quad(pose, vc, 1, k * cb, xa, xb, y0, y1, 10, 10, 14, 90, 90);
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
        // Shader packs skip the debug render type, so with shaders the wall goes through the dragon rays' pipeline
        // (same vertex format, drawn as triangles). Lightning's would do too, but it writes depth: ice and other
        // see-through blocks drawn after it vanished behind the wall.
        boolean shaders = shadersOn();
        TRIANGLES = shaders;
        var type = shaders ? RenderTypes.dragonRays() : RenderTypes.debugQuads();
        event.getSubmitNodeCollector().submitCustomGeometry(poses, type, (pose, vc) -> {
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

    /** Emit each quad as two triangles (the dragon rays' pipeline draws triangles). */
    private static boolean TRIANGLES;
    private static final int[] QUAD = {0, 1, 2, 3}, TRIS = {0, 1, 2, 0, 2, 3};

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, int axis, float line, float a0, float a1,
                             float y0, float y1, int r, int g, int b, int alphaLow, int alphaHigh) {
        float[][] v = {{a0, y0, alphaLow}, {a1, y0, alphaLow}, {a1, y1, alphaHigh}, {a0, y1, alphaHigh}};
        for (int pass = 0; pass < 2; pass++) {
            for (int k : TRIANGLES ? TRIS : QUAD) {
                float[] p = v[pass == 0 ? k : 3 - k];
                float x = axis == 0 ? line : p[0], z = axis == 0 ? p[0] : line;
                vc.addVertex(pose, x, p[1], z).setColor(r, g, b, (int) p[2]);
            }
        }
    }

    private static void flat(PoseStack.Pose pose, VertexConsumer vc, int axis, float from, float to, float a0, float a1,
                             float y, int r, int g, int b, int alpha) {
        float[][] v = {{from, a0}, {from, a1}, {to, a1}, {to, a0}};
        for (int pass = 0; pass < 2; pass++) {
            for (int k : TRIANGLES ? TRIS : QUAD) {
                float[] p = v[pass == 0 ? k : 3 - k];
                float x = axis == 0 ? p[0] : p[1], z = axis == 0 ? p[1] : p[0];
                vc.addVertex(pose, x, y, z).setColor(r, g, b, alpha);
            }
        }
    }
}
