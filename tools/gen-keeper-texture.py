#!/usr/bin/env python3
"""Paints the Keeper of the Sea's texture (256 x 128, box UVs of client/KeeperOfTheSeaModel).

Original art, drawn from scratch: pale bone-white hide, darker along the back, a lighter grooved belly,
old grey scars, small milky eyes and a long mouth line. Deterministic (fixed seed).

    python3 tools/gen-keeper-texture.py   # writes src/main/resources/assets/dominion/textures/entity/keeper_of_the_sea.png
"""
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion",
                   "textures", "entity", "keeper_of_the_sea.png")
W, H = 256, 128

# name: (u, v, w, h, d) as passed to texOffs(u, v).addBox(.., w, h, d) in the model.
BOXES = {
    "body": (0, 0, 16, 14, 32),
    "head": (96, 0, 14, 12, 14),
    "jaw": (152, 0, 12, 4, 12),
    "dorsal": (200, 0, 2, 4, 6),
    "tail": (96, 26, 10, 8, 16),
    "fluke": (0, 46, 28, 2, 10),
    "fin": (76, 50, 14, 1, 10),
    "fin_tip": (124, 50, 18, 1, 8),
}

BACK = (196, 194, 186)
SIDE = (220, 218, 210)
BELLY = (238, 236, 228)
GROOVE = (200, 197, 188)
SCAR = (138, 136, 132)
EYE = (92, 104, 116)
EYE_GLINT = (214, 224, 232)
MOUTH = (70, 64, 66)

rng = random.Random(20261130)
img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
px = img.load()


def jitter(c, amount=7):
    d = rng.randint(-amount, amount)
    return tuple(max(0, min(255, x + d)) for x in c) + (255,)


def fill(x0, y0, w, h, base, amount=7):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            px[x, y] = jitter(base, amount)


def faces(u, v, w, h, d):
    """Box UV faces: name -> (x, y, width, height)."""
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "east": (u, v + d, d, h),
        "north": (u + d, v + d, w, h),
        "west": (u + d + w, v + d, d, h),
        "south": (u + 2 * d + w, v + d, w, h),
    }


def side_gradient(x0, y0, w, h):
    """Sides fade from the darker back (top rows) to the pale belly (bottom rows)."""
    for y in range(y0, y0 + h):
        t = (y - y0) / max(1, h - 1)
        base = tuple(int(BACK[i] * (1 - t) + BELLY[i] * t) for i in range(3))
        for x in range(x0, x0 + w):
            px[x, y] = jitter(base, 6)


def scars(x0, y0, w, h, n):
    for _ in range(n):
        x, y = rng.randrange(x0, x0 + w), rng.randrange(y0, y0 + h)
        length = rng.randint(3, 9)
        dx = rng.choice([1, 1, 1, 0])
        for i in range(length):
            xx, yy = x + i * dx, y + (i // 3 if rng.random() < 0.5 else 0)
            if x0 <= xx < x0 + w and y0 <= yy < y0 + h:
                px[xx, yy] = jitter(SCAR, 10)


for name, (u, v, w, h, d) in BOXES.items():
    f = faces(u, v, w, h, d)
    fill(*f["top"], BACK)
    fill(*f["bottom"], BELLY, 4)
    for side in ("east", "west", "north", "south"):
        side_gradient(*f[side])
    # Long grooves on the underside, running nose to tail.
    bx, by, bw, bh = f["bottom"]
    for x in range(bx + 1, bx + bw - 1, 2):
        for y in range(by, by + bh):
            px[x, y] = jitter(GROOVE, 4)
    if name in ("body", "head", "tail"):
        for side in ("east", "west", "top"):
            sx, sy, sw, sh = f[side]
            scars(sx, sy, sw, sh, {"body": 9, "head": 3, "tail": 3}[name])

# Small milky eyes low on each side of the head, toward the snout; and the mouth line across the snout.
u, v, w, h, d = BOXES["head"]
f = faces(u, v, w, h, d)
for side, front_at_start in (("east", False), ("west", True)):
    sx, sy, sw, sh = f[side]
    ex = sx + (3 if front_at_start else sw - 5)
    ey = sy + sh - 5
    for dx in range(2):
        px[ex + dx, ey] = EYE + (255,)
    px[ex + (0 if front_at_start else 1), ey] = EYE_GLINT + (255,)
nx, ny, nw, nh = f["north"]
for x in range(nx, nx + nw):
    px[x, ny + nh - 2] = jitter(MOUTH, 5)
# The mouth line runs back along both sides of the head too.
for side in ("east", "west"):
    sx, sy, sw, sh = f[side]
    for x in range(sx, sx + sw):
        px[x, sy + sh - 2] = jitter(MOUTH, 5)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT)
print("wrote", os.path.normpath(OUT))
