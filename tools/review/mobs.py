"""Mob models for the review renderer: vanilla's box layouts, copied by hand from the 26.3 model classes
(HumanoidModel, SkeletonModel, CreeperModel, SpiderModel, WitherBossModel) and Dominion's KeeperOfTheSeaModel.

A model is a list of parts. Each part has a pivot, a rotation (degrees, applied z then y then x as ModelPart does),
an optional parent, and boxes: (uv, corner, size, inflate, mirror). Model space is y down, front at -z, in pixels.
"""
import math, os, sys
import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import *

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import token_looks

DEG = 180 / math.pi
# model space (y down, front at -z, pixels) to world space (y up, mob facing +z, feet at y 0, blocks)
TO_WORLD = mul(T(0, 1.501, 0), S(1, -1, -1), S(1 / 16))


def P(name, pivot, boxes, rot=(0, 0, 0), parent=None):
    return {"name": name, "pivot": pivot, "boxes": boxes, "rot": rot, "parent": parent}


def humanoid(arm=4, leg=4, split=True, inflate=0.0, arms_out=True, hat=False):
    """Zombie-like (4 pixel limbs, 64x64 with its own left limbs when split) or skeleton-like (2 pixel limbs, mirrored)."""
    ax = -90 if arms_out else 0
    if arm == 4:
        ra = [((40, 16), (-3, -2, -2), (4, 12, 4), inflate, False)]
        la = [((32, 48) if split else (40, 16), (-1, -2, -2), (4, 12, 4), inflate, not split)]
        rl = [((0, 16), (-2, 0, -2), (4, 12, 4), inflate, False)]
        ll = [((16, 48) if split else (0, 16), (-2, 0, -2), (4, 12, 4), inflate, not split)]
        lp = 1.9
    else:
        ra = [((40, 16), (-1, -2, -1), (2, 12, 2), inflate, False)]
        la = [((40, 16), (-1, -2, -1), (2, 12, 2), inflate, True)]
        rl = [((0, 16), (-1, 0, -1), (2, 12, 2), inflate, False)]
        ll = [((0, 16), (-1, 0, -1), (2, 12, 2), inflate, True)]
        lp = 2.0
    head = [((0, 0), (-4, -8, -4), (8, 8, 8), inflate, False)]
    if hat:
        head.append(((32, 0), (-4, -8, -4), (8, 8, 8), inflate + 0.5, False))
    return [P("head", (0, 0, 0), head),
            P("body", (0, 0, 0), [((16, 16), (-4, 0, -2), (8, 12, 4), inflate, False)]),
            P("right_arm", (-5, 2, 0), ra, (ax, 0, 0)), P("left_arm", (5, 2, 0), la, (ax, 0, 0)),
            P("right_leg", (-lp, 12, 0), rl), P("left_leg", (lp, 12, 0), ll)]


def creeper():
    leg = lambda: [((0, 16), (-2, 0, -2), (4, 6, 4), 0, False)]
    return [P("head", (0, 6, 0), [((0, 0), (-4, -8, -4), (8, 8, 8), 0, False)]),
            P("body", (0, 6, 0), [((16, 16), (-4, 0, -2), (8, 12, 4), 0, False)]),
            P("l1", (-2, 18, 4), leg()), P("l2", (2, 18, 4), leg()), P("l3", (-2, 18, -4), leg()), P("l4", (2, 18, -4), leg())]


def spider():
    parts = [P("head", (0, 15, -3), [((32, 4), (-4, -4, -8), (8, 8, 8), 0, False)]),
             P("neck", (0, 15, 0), [((0, 0), (-3, -3, -3), (6, 6, 6), 0, False)]),
             P("abdomen", (0, 15, 9), [((0, 12), (-5, -4, -6), (10, 8, 12), 0, False)])]
    q, e, mz = 45.0, 22.5, 0.58119464 * DEG
    for i, (z, ry, rz) in enumerate(((2, q, q), (1, e, mz), (0, -e, mz), (-1, -q, q))):
        parts.append(P("r%d" % i, (-4, 15, z), [((18, 0), (-15, -1, -1), (16, 2, 2), 0, False)], (0, ry, -rz)))
        parts.append(P("l%d" % i, (4, 15, z), [((18, 0), (-1, -1, -1), (16, 2, 2), 0, True)], (0, -ry, rz)))
    return parts


def wither():
    rx = 0.20420352 * DEG
    return [P("shoulders", (0, 0, 0), [((0, 16), (-10, 3.9, -0.5), (20, 3, 3), 0, False)]),
            P("ribcage", (-2, 6.9, -0.5), [((0, 22), (0, 0, 0), (3, 10, 3), 0, False), ((24, 22), (-4, 1.5, 0.5), (11, 2, 2), 0, False),
                                             ((24, 22), (-4, 4, 0.5), (11, 2, 2), 0, False), ((24, 22), (-4, 6.5, 0.5), (11, 2, 2), 0, False)], (rx, 0, 0)),
            P("tail", (-2, 6.9 + math.cos(rx / DEG) * 10, -0.5 + math.sin(rx / DEG) * 10), [((12, 22), (0, 0, 0), (3, 6, 3), 0, False)], (0.83252203 * DEG, 0, 0)),
            P("centre_head", (0, 0, 0), [((0, 0), (-4, -4, -4), (8, 8, 8), 0, False)]),
            P("right_head", (-8, 4, 0), [((32, 0), (-4, -4, -4), (6, 6, 6), 0, False)]),
            P("left_head", (10, 4, 0), [((32, 0), (-4, -4, -4), (6, 6, 6), 0, False)])]


def sea_keeper(wing=0.2 * DEG, jaw=0.0, pose=None):
    """client/KeeperOfTheSeaModel, fins at rest (drooping a little). pose: KeeperOfTheSeaModel.pose's eight numbers
    (radians): body pitch, body roll, head, jaw, tail, fluke, fin tuck, fin thrash (drawn at its peak)."""
    bp, br, hd, jw, tl, fl, tuck, thrash = [v * DEG for v in (pose or [0] * 8)]
    jaw = max(jaw, jw); wing = wing + tuck + thrash
    return [P("body", (0, 17, 0), [((0, 0), (-8, -7, -12), (16, 14, 24), 0, False)], (bp, 0, br)),
            P("head", (0, -1, -12), [((80, 0), (-8, -8, -20), (16, 15, 20), 0, False)], (hd, 0, 0), parent="body"),
            P("nose", (0, 0, -20), [((152, 0), (-7, -7, -3), (14, 12, 3), 0, False)], parent="head"),
            P("jaw", (0, 7, -2), [((186, 0), (-3, 0, -16), (6, 3, 16), 0, False)], (jaw, 0, 0), parent="head"),
            P("teeth", (0, 0, 0), [((190, 22), (-2.5, -1, -15), (5, 1, 12), 0, False)], parent="jaw"),
            P("hump", (0, -7, 6), [((0, 40), (-1.5, -3, -4), (3, 3, 8), 0, False)], parent="body"),
            P("harpoon_left", (4, -6.5, -5), [((228, 40), (-0.5, -9, -0.5), (1, 9, 1), 0, False)], (-0.35 * DEG, 0, 0.45 * DEG), parent="body"),
            P("harpoon_right", (-3, -6.5, 4), [((228, 40), (-0.5, -9, -0.5), (1, 9, 1), 0, False)], (0.3 * DEG, 0, -0.55 * DEG), parent="body"),
            P("tail", (0, -1, 12), [((24, 40), (-6, -5, 0), (12, 10, 10), 0, False)], (tl, 0, 0), parent="body"),
            P("tail_tip", (0, 0, 10), [((70, 40), (-3.5, -3.5, 0), (7, 7, 8), 0, False)], (tl, 0, 0), parent="tail"),
            P("fluke", (0, 0, 8), [
                    ((0, 64), (-1.5, -1.5, -0.05), (3, 3, 6), 0, False),
                    ((24, 64), (1.25, -1.35, -0.1), (4, 3, 9), 0, False),
                    ((50, 64), (5, -1, 1), (4, 2, 10), 0, False),
                    ((80, 64), (8.75, -0.85, 3), (3, 2, 7), 0, False),
                    ((102, 64), (11.5, -0.5, 5.5), (3, 1, 5), 0, False),
                    ((120, 64), (14.25, -0.35, 8), (2, 1, 4), 0, False),
                    ((24, 64), (-5.25, -1.35, -0.1), (4, 3, 9), 0, True),
                    ((50, 64), (-9, -1, 1), (4, 2, 10), 0, True),
                    ((80, 64), (-11.75, -0.85, 3), (3, 2, 7), 0, True),
                    ((102, 64), (-14.5, -0.5, 5.5), (3, 1, 5), 0, True),
                    ((120, 64), (-16.25, -0.35, 8), (2, 1, 4), 0, True)],
              (fl, 0, 0), parent="tail_tip"),
            P("left_fin", (8, 4.5, -7), [
                    ((0, 84), (-0.05, -0.5, -4), (3, 1, 7), 0, False),
                    ((22, 84), (2.6, -1.5, -3), (4, 3, 7), 0, False)],
              (0, 0, wing), parent="body"),
            P("left_fin_tip", (6.25, 0, 1.25), [
                    ((48, 84), (-1, -1, -3), (9, 2, 7), 0, False),
                    ((82, 84), (7.75, -0.5, -2), (3, 1, 5), 0, False),
                    ((100, 84), (10.5, -0.35, -1), (1, 1, 3), 0, False)],
              (0, -1.05 * DEG, thrash * 0.6), parent="left_fin"),
            P("right_fin", (-8, 4.5, -7), [
                    ((0, 84), (-2.95, -0.5, -4), (3, 1, 7), 0, True),
                    ((22, 84), (-6.6, -1.5, -3), (4, 3, 7), 0, True)],
              (0, 0, -wing), parent="body"),
            P("right_fin_tip", (-6.25, 0, 1.25), [
                    ((48, 84), (-8, -1, -3), (9, 2, 7), 0, True),
                    ((82, 84), (-10.75, -0.5, -2), (3, 1, 5), 0, True),
                    ((100, 84), (-11.5, -0.35, -1), (1, 1, 3), 0, True)],
              (0, 1.05 * DEG, -thrash * 0.6), parent="right_fin")]


def _box(scene, tex, uv, lo, size, inflate, mirror, m, tint=None):
    """One box with vanilla's box UV layout, a quad per texel. `tex` is an HxWx4 float array.

    As in ModelPart.Cube, the top and bottom patches both have the box's front (-z) edge at their high-v end. Corners
    are listed so that each face's normal points out of the box, because the renderer lights a face by that normal.
    """
    x0, y0, z0 = lo; w, h, d = size; u, v = uv
    W, H, D = max(1, int(round(w))), max(1, int(round(h))), max(1, int(round(d)))   # texels along each axis
    gx = lambda i: x0 - inflate + i * (w + 2 * inflate) / W
    gy = lambda j: y0 - inflate + j * (h + 2 * inflate) / H
    gz = lambda k: z0 - inflate + k * (d + 2 * inflate) / D
    cx = x0 + w / 2
    th, tw = tex.shape[:2]

    def put(q, tu, tv):
        tu, tv = int(tu), int(tv)
        if not (0 <= tu < tw and 0 <= tv < th):
            return
        c = tex[tv, tu]
        if c[3] < 25:
            return
        if mirror:
            q = [(2 * cx - p[0], p[1], p[2]) for p in reversed(q)]   # reversed, or the reflection turns it inside out
        rgb = c[:3] * tint if tint is not None else c[:3]
        scene.quad(q, tuple(rgb), m)
    X0, X1, Y0, Y1, Z0, Z1 = gx(0), gx(W), gy(0), gy(H), gz(0), gz(D)
    for i in range(W):
        for j in range(H):   # front (-z) and back (+z)
            put([(gx(i), gy(j), Z0), (gx(i), gy(j + 1), Z0), (gx(i + 1), gy(j + 1), Z0), (gx(i + 1), gy(j), Z0)], u + D + i, v + D + j)
            put([(gx(i), gy(j), Z1), (gx(i + 1), gy(j), Z1), (gx(i + 1), gy(j + 1), Z1), (gx(i), gy(j + 1), Z1)], u + D + W + D + (W - 1 - i), v + D + j)
        for k in range(D):   # top (model -y) and bottom
            put([(gx(i), Y0, gz(k)), (gx(i + 1), Y0, gz(k)), (gx(i + 1), Y0, gz(k + 1)), (gx(i), Y0, gz(k + 1))], u + D + i, v + (D - 1 - k))
            put([(gx(i), Y1, gz(k)), (gx(i), Y1, gz(k + 1)), (gx(i + 1), Y1, gz(k + 1)), (gx(i + 1), Y1, gz(k))], u + D + W + i, v + (D - 1 - k))
    for k in range(D):
        for j in range(H):   # the model's -x side and +x side
            put([(X0, gy(j), gz(k)), (X0, gy(j), gz(k + 1)), (X0, gy(j + 1), gz(k + 1)), (X0, gy(j + 1), gz(k))], u + (D - 1 - k), v + D + j)
            put([(X1, gy(j), gz(k)), (X1, gy(j + 1), gz(k)), (X1, gy(j + 1), gz(k + 1)), (X1, gy(j), gz(k + 1))], u + D + W + k, v + D + j)


def add_model(scene, parts, tex, m=None, tint=None, only=None):
    """Adds a mob at the origin (feet at y 0, facing +z), or under matrix m."""
    by = {p["name"]: p for p in parts}

    def mat(p):
        pv = p["pivot"]; xr, yr, zr = p["rot"]
        local = mul(T(*pv), R("z", zr), R("y", yr), R("x", xr))
        return mat(by[p["parent"]]) @ local if p["parent"] else local
    base = TO_WORLD if m is None else m @ TO_WORLD
    t = None if tint is None else np.array(tint, float) / 255
    for p in parts:
        if only and p["name"] not in only:
            continue
        pm = base @ mat(p)
        for uv, lo, size, inflate, mirror in p["boxes"]:
            _box(scene, tex, uv, lo, size, inflate, mirror, pm, t)


# ----- token mobs -----

VT = {"zombie": "zombie/zombie", "husk": "zombie/husk", "drowned": "zombie/drowned", "skeleton": "skeleton/skeleton",
      "stray": "skeleton/stray", "bogged": "skeleton/bogged", "spider": "spider/spider", "creeper": "creeper/creeper"}
OVER = {"drowned": "zombie/drowned_outer_layer", "stray": "skeleton/stray_overlay", "bogged": "skeleton/bogged_overlay"}


def vanilla_img(path):
    return Image.open(os.path.join(VANILLA, "assets/minecraft/textures/entity", path + ".png")).convert("RGBA")


def arr(img):
    return np.asarray(img).astype(float)


def looks(path=None):
    return token_looks.parse(path or os.path.join(ROOT, "src/main/resources/assets/dominion/token_looks.txt"))


def token_textures(base, ops=None, tid=""):
    """(body texture, overlay texture or None) as arrays; ops None gives the vanilla mob."""
    body = vanilla_img(VT[base])
    over = vanilla_img(OVER[base]) if base in OVER else None
    if ops is not None:
        body = token_looks.apply(base, body, ops, tid)
        if base == "drowned":
            over = token_looks.apply("drowned_outer", over, ops, tid)
        if base in ("stray", "bogged"):
            over = token_looks.apply(base + "_outer", over, {**ops, "rect": []}, tid)
    return arr(body), (arr(over) if over is not None else None)


EYE_AT = {"zombie": [(9, 12), (10, 12), (13, 12), (14, 12)], "creeper": [(9, 10), (10, 10), (9, 11), (10, 11), (13, 10), (14, 10), (13, 11), (14, 11)]}
for _b in ("husk", "drowned", "skeleton", "stray", "bogged"):
    EYE_AT[_b] = EYE_AT["zombie"]


def eye_colour(biome):
    """Twin of TokenLooks.eyeColour: the glow colour by home climate."""
    if "ocean" in biome: return (0x40, 0xff, 0xd0)
    if biome.startswith(("snowy", "frozen")) or biome in ("ice_spikes", "grove", "jagged_peaks"): return (0x80, 0xd8, 0xff)
    if any(k in biome for k in ("desert", "savanna", "badlands")): return (0xff, 0xa0, 0x30)
    return (0xc8, 0xff, 0x50)


def add_token(scene, base, ops=None, tid="", m=None, scale=1.0, eyes=None):
    """eyes=(r,g,b): draw only the glow layer (body black, eye texels in that colour), for a night composite."""
    body, over = token_textures(base, ops, tid)
    if eyes is not None:
        body = body.copy(); body[..., :3] = 0
        for x, y in EYE_AT.get(base, []):
            body[y, x] = (*eyes, 255)
        if over is not None:
            over = over.copy(); over[..., :3] = 0
    if scale != 1.0:
        m = (np.eye(4) if m is None else m) @ S(scale)
    if base in ("zombie", "husk", "drowned"):
        add_model(scene, humanoid(4, 4, split=body[52, 36, 3] > 25, hat=True), body, m)
        if over is not None:
            add_model(scene, humanoid(4, 4, split=over[52, 36, 3] > 25, inflate=0.25), over, m)
    elif base in ("skeleton", "stray", "bogged"):
        add_model(scene, humanoid(2, 2, arms_out=False), body, m)
        if over is not None:
            add_model(scene, humanoid(4, 4, split=False, inflate=0.25, arms_out=False), over, m)
    elif base == "creeper":
        add_model(scene, creeper(), body, m)
    elif base == "spider":
        add_model(scene, spider(), body, m)


HEIGHT = {"zombie": 1.95, "husk": 1.95, "drowned": 1.95, "skeleton": 1.99, "stray": 1.99, "bogged": 1.99, "creeper": 1.7, "spider": 0.9}
