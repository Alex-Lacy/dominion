#!/usr/bin/env python3
"""Draws the nutrition rework's art from scratch: the three combo foods, the Feast, the lunch box, and the three
effect icons. Each effect icon is its food's silhouette in the effect's own colour (stew bowl for Hearty, a
leaping salmon for Brisk, a scored loaf for Sustained), so the buff bar tells you what you ate.

    python3 tools/gen-nutrition-art.py
"""
import os

from PIL import Image

TEX = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures")

# Item sprites are inked the way vanilla inks food: no black outline and no noise. Each edge is a darker shade of
# the colour beside it, the light comes from the upper left, and every material is a short ramp of flat steps.
# The colours are shared between the sprites, so the Feast's stew, loaf and salmon match the real ones.
WOOD = {"K": (60, 36, 20), "d": (98, 62, 34), "w": (136, 92, 52), "W": (172, 124, 72), "V": (200, 156, 100)}
BROTH = {"r": (104, 22, 40), "R": (148, 34, 54), "Q": (182, 52, 72), "M": (216, 88, 122), "B": (112, 66, 40),
         "b": (150, 96, 60)}
STEAM = {"s": (236, 236, 230), "z": (200, 202, 200)}
CRUST = {"k": (94, 52, 22), "D": (138, 82, 34), "T": (178, 118, 56), "L": (208, 152, 82), "h": (230, 186, 116)}
CRUMB = {"C": (246, 224, 172), "c": (222, 192, 136), "e": (170, 130, 78), "m": (214, 58, 50), "g": (246, 170, 44)}
FLESH = {"p": (128, 44, 28), "f": (186, 76, 46), "P": (232, 118, 78), "S": (250, 174, 132)}
HONEY = {"a": (168, 86, 10), "A": (226, 136, 24), "H": (255, 204, 84), "t": (92, 46, 28), "F": (150, 82, 48)}
GOLD = {"n": (126, 82, 16), "G": (198, 142, 28), "y": (244, 204, 56), "Y": (255, 240, 124)}
TIN = {"X": (58, 62, 72), "x": (98, 104, 114), "i": (140, 146, 156), "I": (178, 184, 192), "J": (214, 218, 224),
       "U": (242, 244, 246)}
BRASS = {"q": (146, 100, 28), "u": (224, 178, 62), "E": (252, 224, 128)}
LEATHER = {"o": (86, 48, 24), "l": (146, 90, 48), "N": (186, 126, 72)}
PAL = {}
for ramp in (WOOD, BROTH, STEAM, CRUST, CRUMB, FLESH, HONEY, GOLD, TIN, BRASS, LEATHER):
    assert not set(ramp) & set(PAL), ramp
    PAL.update(ramp)

ITEMS = {
    # A wooden bowl of beet broth: beef chunks (brown), beetroot slices (pink), steam above.
    "beef_and_beet_stew": [
        "................",
        "................",
        ".......s........",
        "......z...s.....",
        ".......s.z......",
        "................",
        "...dwwwwwwwwd...",
        "..dRQMMRRbBRrd..",
        ".dRRbBRQMMRRRrK.",
        ".KWRRRRbBRQRrWK.",
        ".KVWWrrrrrrWWwK.",
        "..KwWWWWWWWwdK..",
        "..KdwwwwwwwddK..",
        "...KddwwwwddK...",
        "....KddddddK....",
        ".....KKKKKK.....",
    ],
    # A tail-on side of salmon, cut flat at the right, the honey poured over its back and dripping off the belly.
    "honey_glazed_salmon": [
        "................",
        "................",
        "................",
        ".t......aHHAa...",
        "tFt...aHHAAAAAa.",
        "tFF.aHAAAAHAAAPp",
        ".tFFAAAPAAPAPSPp",
        "..FFfPAPSPPSPPSp",
        "..FFfPPPSPPSPPSp",
        ".tFFfPPSPPSPPSPp",
        "tFF..pfPPPPAPfp.",
        "tFt....pppAapp..",
        "..........A.....",
        "..........H.....",
        "................",
        "................",
    ],
    # A scored loaf with a cut end: melon (red) and glow berries (gold) in the crumb.
    "fruit_loaf": [
        "................",
        "................",
        "................",
        "...DDDDDDDD.....",
        "..DhhLLhLLLDe...",
        ".DhLDLLLDLLTCCe.",
        ".DLDLLLDLLTCCCCe",
        "DLLLLLLLTDCCmCCe",
        "DTTTTTTTTDCgCCCe",
        "kTTTTTTTTDCCCmCe",
        "kDTTTTTTTDCmCgce",
        "kDDTTTTTDDcCCcce",
        ".kDDDDDDDDkccce.",
        "..kkkkkkkkkeeee.",
        "................",
        "................",
    ],
    # A gold platter: the stew behind on the left, the loaf behind on the right, the salmon across the front.
    "feast": [
        "................",
        "................",
        "................",
        "...KwwK..DDDD...",
        "..KRRMRKDLLLTD..",
        "..WRMRwWDLTCmCD.",
        "..KWwwwKDTTCACD.",
        ".nGKwwKyyGKDDDGn",
        "nGYGFGAHAAAPfGYn",
        "nYYyGFPSPPSPPfYn",
        "nGYGFGfPPAPPfGGn",
        ".nGYYyyGGGGyYGn.",
        "..nGGGGGGGGGGn..",
        "...nnnnnnnnnn...",
        "................",
        "................",
    ],
    # A tin box with a brass latch and a leather handle.
    "lunch_box": [
        "................",
        "................",
        ".....lNNNNl.....",
        "....lNloooll....",
        "....lo....lo....",
        ".xxxxxxxxxxxxxx.",
        "xUJJJJJJJJJJJJIX",
        "xJIIIIIIIIIIIIiX",
        "xxxxxxxEuxxxxxxX",
        "xJIIIIIuqIIIIIiX",
        "xIIIIIIIIIIIIIiX",
        "xIIIIIIIIIIIIiiX",
        "xIiiiiiiiiiiiiiX",
        "XixxxxxxxxxxxxxX",
        ".XXXXXXXXXXXXXX.",
        "................",
    ],
}

# Effect icons: o outline, 1 lit, 2 body, 3 shaded, s steam / speed line, k eye. Tinted from the effect's colour.
ICONS = {
    "hearty": (0xC0602A, [
        "..................",
        "..................",
        "......s....s......",
        ".....s....s.......",
        "......s....s......",
        ".....s....s.......",
        "..................",
        ".oooooooooooooooo.",
        ".o11111111111111o.",
        ".o21122222222223o.",
        "..o222222222223o..",
        "..o222222222233o..",
        "...o2222222233o...",
        "....o23333333o....",
        ".....oooooooo.....",
        "....o33333333o....",
        "....oooooooooo....",
        "..................",
    ]),
    "brisk": (0x6FC3E0, [
        "..................",
        "..................",
        "..................",
        "..........oooo....",
        "........oo1111o...",
        "..oo...o1111122o..",
        ".o11o.o111222k2o..",
        ".o122o12222222222o",
        "..o2222222222222o.",
        ".o223o32222222233o",
        ".o33o.o3333333oo..",
        "..oo...ooooooo....",
        "..................",
        "...sssss..sss.....",
        "......ssss...ss...",
        "..................",
        "..................",
        "..................",
    ]),
    "sustained": (0xD9B44A, [
        "..................",
        "..................",
        "..................",
        "..................",
        ".....oooooooo.....",
        "...oo11111111oo...",
        "..o113111311131o..",
        ".o11311131113112o.",
        ".o11111111111122o.",
        ".o12222222222222o.",
        ".o22222222222223o.",
        "..o333333333333o..",
        "...oooooooooooo...",
        "..................",
        "..................",
        "..................",
        "..................",
        "..................",
    ]),
}


def draw(rows, size, colour_of, path):
    assert len(rows) == size and all(len(r) == size for r in rows), (path, [len(r) for r in rows])
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                im.putpixel((x, y), colour_of(ch) + (255,))
    im.save(path)
    print("wrote", os.path.relpath(path, TEX))


def item_colour(ch):
    return PAL[ch]


def icon_colour(rgb):
    r, g, b = rgb >> 16, rgb >> 8 & 255, rgb & 255
    shades = {
        "1": tuple(min(255, int(c + (255 - c) * 0.45)) for c in (r, g, b)),
        "2": (r, g, b),
        "3": tuple(int(c * 0.68) for c in (r, g, b)),
        "o": tuple(int(c * 0.22) for c in (r, g, b)),
        "k": tuple(int(c * 0.22) for c in (r, g, b)),
        "s": tuple(min(255, int(c + (255 - c) * 0.75)) for c in (r, g, b)),
    }
    return lambda ch: shades[ch]


def main():
    for name, rows in ITEMS.items():
        draw(rows, 16, item_colour, os.path.join(TEX, "item", name + ".png"))
    for name, (rgb, rows) in ICONS.items():
        draw(rows, 18, icon_colour(rgb), os.path.join(TEX, "mob_effect", name + ".png"))


if __name__ == "__main__":
    main()
