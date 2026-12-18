#!/usr/bin/env python3
"""Draws the nutrition rework's art from scratch: the three combo foods, the Feast, the lunch box, and the three
effect icons. Each effect icon is its food's silhouette in the effect's own colour (stew bowl for Hearty, a
leaping salmon for Brisk, a scored loaf for Sustained), so the buff bar tells you what you ate.

    python3 tools/gen-nutrition-art.py
"""
import os
import random

from PIL import Image

TEX = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures")
rng = random.Random(20261218)

PAL = {
    "o": (48, 34, 28),      # outline
    # stew and bowl
    "R": (142, 38, 58),     # beet broth
    "M": (196, 62, 104),    # beet slice
    "B": (112, 70, 44),     # beef
    "W": (176, 128, 80),    # bowl rim, lit
    "w": (140, 96, 56),     # bowl
    "d": (100, 66, 38),     # bowl, shaded
    "s": (226, 226, 220),   # steam
    # salmon and honey
    "P": (232, 126, 86),    # cooked salmon
    "S": (248, 178, 140),   # fat line
    "D": (170, 82, 52),     # seared edge / dark crust
    "A": (232, 160, 40),    # honey glaze
    "H": (255, 214, 96),    # honey highlight
    # loaf
    "L": (214, 164, 98),    # crust, lit
    "T": (186, 132, 72),    # crust
    "m": (222, 64, 58),     # melon
    "g": (250, 176, 40),    # glow berry
    "C": (244, 222, 170),   # crumb
    "c": (214, 186, 132),   # crumb, shaded
    # platter
    "Y": (236, 196, 84),    # gold
    "G": (184, 138, 44),    # gold, shaded
    # lunch box
    "J": (214, 218, 222),   # tin, lit
    "I": (176, 182, 188),   # tin
    "i": (142, 148, 156),   # tin, shaded
    "x": (98, 104, 112),    # seam
    "y": (212, 168, 60),    # brass latch
    "l": (150, 96, 52),     # leather handle
}
PLAIN = set("oskyHgm")

ITEMS = {
    "beef_and_beet_stew": [
        "................",
        "................",
        ".......s........",
        "......s...s.....",
        ".......s.s......",
        "................",
        "...oooooooooo...",
        "..oRRMRRBRRRRo..",
        ".oRRBRRRMMRRBRo.",
        ".oWRRRRBRRRRRWo.",
        ".owWWRRRRRRWWwo.",
        "..owwWWWWWWwwo..",
        "..odwwwwwwwwdo..",
        "...oddwwwwddo...",
        "....oddddddo....",
        ".....oooooo.....",
    ],
    "honey_glazed_salmon": [
        "................",
        "..........ooo...",
        "........ooHHAo..",
        "......ooHHAAPPo.",
        "....ooHAAPPPPSo.",
        "...oHHAPPPSPPPo.",
        "..oHAAPPSPPPPSo.",
        "..oAPPPSPPPPSPo.",
        ".oAPPSPPPPSPPo..",
        ".oPPSPPPPSPPDo..",
        ".oPSPPPPSPDDo...",
        ".oPPPPSPDDoo....",
        "..oPPDDDooA.....",
        "...ooooo..A.....",
        "..........H.....",
        "................",
    ],
    "fruit_loaf": [
        "................",
        "................",
        "................",
        "...oooooooo.....",
        "..oLLLLLLLLoo...",
        ".oLLDLLLDLLDCCo.",
        ".oLDLLLDLLDCCCCo",
        "oLTTTTTTTDCCmCCo",
        "oTTTTTTTTDCgCCCo",
        "oTTTTTTTTDCCCmCo",
        "oDTTTTTTTDCmCgCo",
        "oDDTTTTTTDcCCCco",
        ".oDDDDDDDDDccco.",
        "..ooooooooooooo.",
        "................",
        "................",
    ],
    "feast": [
        "................",
        "................",
        "................",
        "...oooo..oooo...",
        "..oRRMRooLLLLo..",
        "..oRMRRooLmLgLo.",
        "..owRRwooTTgTTo.",
        ".ooowwoPPoTTDDoo",
        "oGGoooPPSPPoooGo",
        "oGYYoPPSPPAHoYGo",
        "oGYYoAPPPAHoYYGo",
        ".oGYYoooooYYYGo.",
        "..oGGGGGGGGGGo..",
        "...oooooooooo...",
        "................",
        "................",
    ],
    "lunch_box": [
        "................",
        "................",
        ".....oooooo.....",
        "....ollllllo....",
        "....olo..olo....",
        ".oooooooooooooo.",
        "oJJJJJJJJJJJJJJo",
        "oIIIIIIIIIIIIIxo",
        "oxxxxxxyyxxxxxxo",
        "oIIIIIIyyIIIIIxo",
        "oIiIIIIIIIIIIixo",
        "oIIIIIIIIIIIIixo",
        "oiiiiiiiiiiiiixo",
        "oxxxxxxxxxxxxxxo",
        ".oooooooooooooo.",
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
    d = 0 if ch in PLAIN else rng.randint(-4, 4)
    return tuple(max(0, min(255, c + d)) for c in PAL[ch])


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
