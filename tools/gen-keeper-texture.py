#!/usr/bin/env python3
"""Paints the Keeper of the Sea's textures (256 x 128, box UVs of client/KeeperOfTheSeaModel).

Original art, drawn from scratch: a white whale. Bone-white hide, greyer along the back, a grooved belly, a hide
crossed with old scars, ivory teeth in a dark mouth, pale eyes, and the iron and rope of harpoons it still
carries. Also writes the glow layer: the eyes alone. Deterministic (fixed seed).

    python3 tools/gen-keeper-texture.py   # writes textures/entity/keeper_of_the_sea.png and ..._eyes.png
"""
import os
import random

from PIL import Image

DIR = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures", "entity")
W, H = 256, 128

# name: (u, v, w, h, d) as passed to texOffs(u, v).addBox(.., w, h, d) in the model.
BOXES = {
    "body": (0, 0, 16, 14, 24),
    "head": (80, 0, 16, 15, 20),
    "nose": (152, 0, 14, 12, 3),
    "jaw": (186, 0, 6, 3, 16),
    "teeth": (190, 22, 5, 1, 12),
    "hump": (0, 40, 3, 3, 8),
    "tail": (24, 40, 12, 10, 10),
    "tail_tip": (70, 40, 7, 7, 8),
    "fluke": (0, 64, 3, 3, 6),
    "fluke_inner": (24, 64, 4, 3, 9),
    "fluke_lobe": (50, 64, 4, 2, 10),
    "fluke_outer": (80, 64, 3, 2, 7),
    "fluke_edge": (102, 64, 3, 1, 5),
    "fluke_tip": (120, 64, 2, 1, 4),
    "fin": (0, 84, 3, 1, 7),
    "fin_base": (22, 84, 4, 3, 7),
    "fin_tip": (48, 84, 9, 2, 7),
    "fin_end": (82, 84, 3, 1, 5),
    "fin_rim": (100, 84, 1, 1, 3),
    "harpoon": (228, 40, 1, 9, 1),
}

BACK = (176, 178, 176)
BELLY = (242, 240, 232)
GROOVE = (206, 203, 194)
SCAR = (120, 120, 120)
SCAR_OLD = (150, 132, 130)
EYE = (190, 255, 245)
SOCKET = (60, 66, 74)
MOUTH = (58, 44, 50)
TOOTH = (236, 228, 196)
IRON = (62, 60, 64)
ROPE = (128, 104, 70)

rng = random.Random(20261202)
img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
eyes = Image.new("RGBA", (W, H), (0, 0, 0, 0))
px = img.load()


def jitter(c, amount=6):
    d = rng.randint(-amount, amount)
    return tuple(max(0, min(255, x + d)) for x in c) + (255,)


def fill(x0, y0, w, h, base, amount=6):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            px[x, y] = jitter(base, amount)


def faces(u, v, w, h, d):
    """Box UV faces: name -> (x, y, width, height)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "east": (u, v + d, d, h),
            "north": (u + d, v + d, w, h), "west": (u + d + w, v + d, d, h), "south": (u + 2 * d + w, v + d, w, h)}


def side_gradient(x0, y0, w, h):
    """Sides fade from the grey back (top rows) to the white belly, most of the way down by the middle."""
    for y in range(y0, y0 + h):
        t = min(1.0, (y - y0) / max(1, h - 1) * 1.7)
        base = tuple(int(BACK[i] * (1 - t) + BELLY[i] * t) for i in range(3))
        for x in range(x0, x0 + w):
            px[x, y] = jitter(base, 5)


def scars(x0, y0, w, h, n):
    """Long rakes and short nicks, some crossing."""
    for _ in range(n):
        x, y = rng.randrange(x0, x0 + w), rng.randrange(y0, y0 + h)
        length, col = rng.randint(4, 12), rng.choice([SCAR, SCAR, SCAR_OLD])
        dx, dy = rng.choice([(1, 0), (1, 0), (1, 1), (1, -1), (0, 1)])
        for i in range(length):
            xx, yy = x + i * dx, y + (i * dy) // 2
            if x0 <= xx < x0 + w and y0 <= yy < y0 + h:
                px[xx, yy] = jitter(col, 8)


# Preserve the original random stream for the harpoons, face and jaw.
def skip_old_paint(w, h, d):
    for amount, count in ((6, w * d), (4, w * d), (5, 2 * (w + d) * h)):
        for _ in range(count):
            rng.randint(-amount, amount)
    for _ in range(w):
        if rng.random() < 0.3:
            rng.randint(-6, 6)


fin_rng = random.Random(731)


def paint_fin(name, f):
    for side, (x, y, width, height) in f.items():
        for j in range(height):
            for i in range(width):
                base = BACK if side == "top" or (side != "bottom" and j == 0) else BELLY
                # Worn trailing margin and old diagonal rakes across the broad paddles.
                if side == "top":
                    if j == 0 and fin_rng.random() < 0.4:   # a top face's first row is its back edge
                        base = SCAR
                    if name == "fin_tip" and 1 <= i <= 6 and j == 1 + i // 2:
                        base = SCAR_OLD
                    if name == "fluke_lobe" and j in (2 + i, 4 + i):
                        base = SCAR
                elif side == "bottom":
                    # A few healed cuts on the pale hide exposed in a breach.
                    if name == "fin_tip" and 2 <= i <= 7 and j == 5 - i // 2:
                        base = SCAR_OLD if 3 <= i <= 5 else GROOVE
                    if name == "fluke_lobe" and j == 3 + i:
                        base = SCAR_OLD if i in (1, 2) else GROOVE
                shade = fin_rng.randint(-6, 6)
                px[x + i, y + j] = tuple(c + shade for c in base) + (255,)


for name, (u, v, w, h, d) in BOXES.items():
    f = faces(u, v, w, h, d)
    if name == "fluke":
        for old in ((30, 2, 10), (14, 1, 10), (18, 1, 8)):
            skip_old_paint(*old)
    if name.startswith(("fin", "fluke")):
        paint_fin(name, f)
        continue
    if name == "teeth":
        for face in f.values():
            fill(*face, MOUTH, 3)
        tx, ty, tw, th = f["top"]
        for y in range(ty, ty + th, 2):       # two rows of pegs along the jaw
            px[tx, y] = jitter(TOOTH, 4); px[tx + tw - 1, y] = jitter(TOOTH, 4)
        for side in ("east", "west"):
            sx, sy, sw, sh = f[side]
            for x in range(sx, sx + sw, 2):
                px[x, sy] = jitter(TOOTH, 4)
        continue
    if name == "harpoon":
        for face in f.values():
            fx, fy, fw, fh = face
            for y in range(fy, fy + fh):
                for x in range(fx, fx + fw):
                    px[x, y] = jitter(ROPE if (y - fy) in (4, 5) else IRON, 4)
        continue
    fill(*f["top"], BACK)
    fill(*f["bottom"], BELLY, 4)
    for side in ("east", "west", "north", "south"):
        side_gradient(*f[side])
    if name in ("body", "tail", "tail_tip"):   # grooves on the underside, nose to tail
        bx, by, bw, bh = f["bottom"]
        for x in range(bx + 1, bx + bw - 1, 2):
            for y in range(by, by + bh):
                px[x, y] = jitter(GROOVE, 4)
    if name in ("body", "head", "tail", "nose"):
        for side in ("east", "west", "top", "north"):
            sx, sy, sw, sh = f[side]
            scars(sx, sy, sw, sh, {"body": 12, "head": 9, "tail": 4, "nose": 3}[name])

# The head: a dark mouth line low along each side, and an eye above its back end, pale in a dark socket.
u, v, w, h, d = BOXES["head"]
f = faces(u, v, w, h, d)
for side, front_at_start in (("east", False), ("west", True)):
    sx, sy, sw, sh = f[side]
    for x in range(sx, sx + sw):
        px[x, sy + sh - 2] = jitter(MOUTH, 4)
    ex = sx + (sw - 6 if front_at_start else 4)
    ey = sy + sh - 6
    for dx in range(-1, 3):
        for dy in range(-1, 2):
            px[ex + dx, ey + dy] = jitter(SOCKET, 4)
    for dx in range(2):
        px[ex + dx, ey] = EYE + (255,)
        eyes.putpixel((ex + dx, ey), EYE + (255,))
# The jaw is all mouth on top.
ju, jv, jw, jh, jd = BOXES["jaw"]
fill(*faces(ju, jv, jw, jh, jd)["top"], MOUTH, 3)

os.makedirs(DIR, exist_ok=True)
img.save(os.path.join(DIR, "keeper_of_the_sea.png"))
eyes.save(os.path.join(DIR, "keeper_of_the_sea_eyes.png"))
print("wrote keeper_of_the_sea.png and keeper_of_the_sea_eyes.png")
