#!/usr/bin/env python3
"""Paint the Keeper of the Sea and its emissive eyes from the model's box UVs."""
import os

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

# Snow, pearl, sea glass, slate and the deep shadows of the mouth.
# Rust and old brass are reserved for the harpoons and their wounds.
palette = dict(zip("W.12345XMTRrboaE", (
    "fffef4 f2f3ee dce4e6 bccdd5 91a7b7 62798f 39475e 19182a "
    "482738 ffe6b0 853e36 d26b44 754337 ffb657 dca066 67fff4"
).split(), strict=True))
colors = {key: tuple(bytes.fromhex(value)) + (255,) for key, value in palette.items()}
img = Image.new("RGBA", (W, H))
eyes = Image.new("RGBA", (W, H))


def surface(name, paint):
    """Sample each face in model coordinates. x grows toward the left fin,
    y down, z aft. Both horizontal UV rectangles begin at the aft edge.
    """
    u, v, w, h, d = BOXES[name]
    for face, s, t, width, height, coords in (
        ("top", d, 0, w, d, lambda i, j: (i, 0, d-1-j)),
        ("bottom", d+w, 0, w, d, lambda i, j: (i, h-1, d-1-j)),
        ("right", 0, d, d, h, lambda i, j: (0, j, d-1-i)),
        ("front", d, d, w, h, lambda i, j: (i, j, 0)),
        ("left", d+w, d, d, h, lambda i, j: (w-1, j, i)),
        ("back", 2*d+w, d, w, h, lambda i, j: (w-1-i, j, d-1)),
    ):
        for j in range(height):
            for i in range(width):
                key = paint(face, *coords(i, j))
                point = u+s+i, v+t+j
                img.putpixel(point, colors[key])
                if key == "E":
                    eyes.putpixel(point, colors[key])


# Draw the flank in profile, nose to tail. Keep the two-unit step above
# the shoulders and the one-unit drop at the belly in the same grid.
cheek = """
WWWWWW...WWWWWWWW...
.WW....11....WWWW..1
...111.....WWWW..112
11..2..WWWWW..111223
.11...WWW..112222333
WWWWWW..112233333222
WWW...11223332221111
..111122222211144455
1122222111133455XXXX
22111.....115XXEEEX5
1...WWWW...125XXEE54
...WW...111123455431
111122233444555321..
5555XXXXXXXXM321..WW
11..1.1.1.1121..WWWW
""".split()
flank = """
22333322111....111222333
333322211...WW...1122334
3222111...WWW..112223344
2111...WWWW..11233334443
1....WWW...1223334433322
..WW...11223334433222111
....112233333322211...WW
111223332222211...WWWW..
3222221111....WWWWW...11
11111....WWWWWW...111222
...WWWWWWWW....112222111
WWWW...WW...1112111...WW
W....111...1111....WWWWW
..111....WWWWWWWWWWW....
""".split()

# Broken, raised edges on old cuts. Coordinates continue past the neck.
def profile(face, y, z):
    if z < 20:
        c = cheek[y][z]
    else:
        c = flank[y-2][z-20]
    left = face == "left"
    for start, end, origin, slope in (
        ((0, 7, 5, -2), (5, 13, 0, 1), (8, 11, 0, 1),
         (17, 27, 7, -2), (30, 36, 4, 1), (33, 37, 4, 1)) if left else
        ((0, 9, 1, 2), (3, 10, 1, 2), (10, 16, 7, -1),
         (16, 24, 0, 1), (26, 34, 11, -2), (37, 42, 3, 1))
    ):
        if start <= z < end:
            delta = y - origin - (z-start)//slope
            if delta == 0:
                return "4" if c in "234" else "3"
            if delta == 1:
                return "W"
    return c


# Forehead folds and a forked scar climbing up from the snout.
brow = """
.WWW32.WW..WWWW.
WWW.3WW..11..WWW
W..3WW.12..11..W
..23.11..WWWW...
W.3.1.WWW..WWWWW
W23WWW..111...W3
.3WW.12....11.3W
3.W.21.WWWWWW3.W
WW.1.WWWW..W3.W3
WWWWWW..11.3.W3W
.WWW.11.WW3.W3WW
1...1.WWW3WW..1.
21.WWWWW3.W..112
21..WWW2.WW.1122
321..WWWWW..1223
3221...WW..12233
33221.....112333
233211...1122332
2233211..1223322
1223321112233221
""".split()
snout = """
.WWW32.WWWWWW.
WW.23WW..111.W
..13..11....1.
WW3.WWWWWWWWWW
W3WW..111...WW
3..122...112..
.11...WWW...11
..WWWWW..WWWW.
11...1111...11
22221111112222
34455555555443
5XXXXXXXXXXXX5
""".split()


def crown(x, z):
    if z < 20:
        return brow[z][x]
    # White crest above a broken slate saddle.
    edge = min(x, 15-x)
    width = (5, 5, 4, 4, 3, 2, 2, 1, 1, 2, 3, 3,
             4, 5, 5, 5, 4, 4, 3, 3, 4, 5, 6, 6)[z-20]
    c = "33221.W"[min(6, max(0, edge-width+4))]
    for cx, cz in ((12, 27), (4, 36)):
        dx, dz = x-cx, z-cz
        if -3 <= dx <= 3 and -4 <= dz <= 4:
            mark = (
                "     2 ", "  2 31 ", " 13rR  ", " 3roR31", "2rRXRr3",
                " 1Rrr21", " 3R 31 ", "21   2 ", "1      "
            )[dz+4][dx+3]
            if mark != " ":
                return mark
    return c

def hide(name, offset):
    def paint(face, x, y, z):
        z += offset
        w, h = BOXES[name][2:4]
        edge = min(x, w-1-x)
        if face == "bottom":
            if z < 20:
                # The upper lip widens behind the snout and pinches in
                # at the hinge. Leave gaps where teeth have broken off.
                lip = (2, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3, 3, 4, 4, 4, 5, 6, 8)[z]
                if edge == 4 and z in (3, 5, 7, 9, 13):
                    return "T"
                if edge >= lip:
                    return "X" if edge > lip or z < 3 else "M"
                if edge == lip-1:
                    return "3"
            # A pair of rakes under the right wing.
            if 25 <= z <= 35 and x < 8:
                cut = (z-25)//2
                if x == cut or (x == cut+3 and z < 32):
                    return "3" if z < 30 else "2"
            # Paired pleats taper and close beneath the tail.
            inset = (max(0, z-30)//7 + (16-w)//2)
            rib = edge + inset
            if 19 <= z < 49 and rib in (2, 5):
                return "2" if z < 30 else "1"
            if rib == 0 or (rib == 1 and z < 25):
                return "1"
            return "W" if rib in (3, 6, 7) else "."
        if face == "top":
            if z < 44:
                return crown(x, z)
            ridge = (2, 2, 1, 1, 0, 0, 1, 1, 2, 3, 2, 2, 1, 1, 0, 0, 0, 0)[z-44]
            return "3321.W"[min(5, max(0, edge-ridge+2))]
        if face in ("left", "right"):
            if z < 44:
                return profile(face, y + (2 if offset else 0), z)
            ridge = (z-44)//2
            line = (4, 3, 2, 2, 3, 3, 2, 1, 1)[ridge]
            return "321.12321.WW"[min(11, y-line+6)]
        if name == "head" and face == "front":
            # One pixel of forehead shows around the inset snout.
            if y == 0:
                return brow[0][x]
            if edge == 0:
                return profile("left" if x else "right", y, 0)
            return "W....1111223451"[y]
        if y == 0:
            return paint("top", x, y, z-offset)
        if edge == 0:
            return paint("left" if x else "right", x, y, z-offset)
        return "2" if y < h//3 else "1" if y < h//2 else "."
    return paint


for part, offset in (("head", 0), ("body", 20), ("tail", 44), ("tail_tip", 54)):
    surface(part, hide(part, offset))


def nose(face, x, y, z):
    if face == "top":
        # The snout starts one pixel in from the head on each side.
        return (snout[0], ".WW32.WWWWWWW.", brow[0][1:-1])[z][x]
    if face == "bottom":
        return "5XXXXXXXXXXXX5"[x]
    if not z:
        return snout[y][x]
    if x == 0:
        return ("..333W.1.135" if z == 1 else "33W.11.1.135")[y]
    return (".W.2.W.1.135" if z == 1 else ".W..3W.1.135")[y]


def jaw(face, x, y, z):
    if face == "top":
        return "M" if x in (0, 5) else "X"
    if face == "bottom":
        return "1.WW.1"[x] if z > 1 else "2....2"[x]
    if y == 0:
        return "T" if z in (1, 3, 5, 7, 11, 13) or (not z and x in (1, 4)) else "M"
    if (x == 0 and z in (6, 7)) or (x == 5 and z == 10):
        return "3" if y == 1 else "2"
    return "1" if y == 1 else "W"


surface("nose", nose)
surface("jaw", jaw)
surface("teeth", lambda f, x, y, z: "T" if x in (0, 4) and z % 2 == 0 else "X")
surface("hump", lambda f, x, y, z: "W" if y == 0 else ".1"[y-1] if z < 6 else "12"[y-1])
surface("harpoon", lambda f, x, y, z: ("5bboab54X" if f in ("front", "left") else "Xbbabb55X")[y])


# A swept white leading edge, storm-grey bar and chipped tips.
# Use one span coordinate across the overlapping boxes of each wing.
def blade(span, inset, fluke):
    def paint(face, x, y, z):
        s, t = span+x, inset+z
        if fluke:
            line = (3, 3, 4, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 10, 11, 11)[s]
            if (s, t) in ((4, 6), (6, 7), (7, 9)):
                return "5"
            if (s, t) in ((4, 7), (6, 8), (7, 10)):
                return "W"
        else:
            line = (2, 2, 3, 3, 4, 4, 4, 4, 4, 3, 3, 3, 4, 4, 4, 4, 4, 4)[s]
            if 7 <= s <= 11 and t == s-6:
                return "W"
        band = t-line
        if face == "bottom":
            return "1.WWW.12321"[max(0, min(10, band+5))]
        if s >= 14:
            return "234"[min(2, s-14)]
        return "2.WW.1234321"[max(0, min(11, band+6))]
    return paint


for part, span, inset in (
    ("fin", 0, 0), ("fin_base", 3, 1), ("fin_tip", 5, 1),
    ("fin_end", 14, 2), ("fin_rim", 17, 3),
    ("fluke_inner", 1, 0), ("fluke_lobe", 5, 1), ("fluke_outer", 9, 3),
    ("fluke_edge", 12, 6), ("fluke_tip", 14, 8),
):
    surface(part, blade(span, inset, part.startswith("fluke")))
surface("fluke", lambda f, x, y, z: blade(0, 0, True)(f, abs(x-1), y, z))

img.save(os.path.join(DIR, "keeper_of_the_sea.png"))
eyes.save(os.path.join(DIR, "keeper_of_the_sea_eyes.png"))
