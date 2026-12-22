#!/usr/bin/env python3
"""Draws the nutrition rework's art from scratch: the three combo foods, the Feast, the lunch box, and the three
effect icons. Each effect icon is its food's silhouette in the effect's own colour (stew bowl for Hearty, a
leaping salmon for Brisk, a scored loaf for Sustained), so the buff bar tells you what you ate.

    python3 tools/gen-nutrition-art.py
"""
import os

from PIL import Image, ImageColor

TEX = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures")

# Shared inks keep the miniature portions on the platter consistent.
PAL = {
    # Walnut bowl and beef
    "w": "#321d0b", "d": "#53300e", "b": "#804c19", "r": "#b97b35",
    "B": "#482017", "e": "#773d28", "E": "#ac6546",
    # Beet broth, sliced beet and steam
    "v": "#590e21", "R": "#96102a", "M": "#cc2643", "m": "#fc6166",
    "s": "#dedac9", "t": "#aea99f",
    # Toasted crust and crumb
    "c": "#68320f", "a": "#984f16", "l": "#bd7525", "L": "#e09b3c",
    "C": "#ffd57e", "u": "#e4aa59",
    # Salmon fillet: seared edge, flesh, fat lines, silver skin and its own honey
    "X": "#43200d", "O": "#6a3312", "D": "#b2522a", "S": "#e0723f", "K": "#ffd2b0",
    "q": "#596464", "Q": "#aab4b2", "z": "#bf730c", "o": "#f0ad1c", "y": "#ffe07a",
    # Honey, berries, brass and gold
    "h": "#87400a", "g": "#d77b06", "G": "#f2ad24", "Y": "#ffda60", "H": "#fff7af",
    # Tin
    "x": "#30313a", "n": "#505463", "N": "#777f8c", "I": "#a4acb5",
    "T": "#d6dade", "W": "#f8fbf6",
}

ITEMS = {
    "beef_and_beet_stew": [
        "................",
        "................",
        ".......t........",
        "......s...s.....",
        ".......s.t......",
        "................",
        "...dddddddddd...",
        "..dvRMvEEeRMvd..",
        ".dvEEvReeBMmMRw.",
        ".breeBRmmMRvvbw.",
        ".drbrMMMMRRbrdw.",
        "..dbrbrrrbbbdw..",
        "..wdbbbbbddddw..",
        "...wdddbbddww...",
        "....wdddddww....",
        ".....wwwwww.....",
    ],
    "honey_glazed_salmon": [
        "................",
        "..........OOO...",
        "........OOyyoO..",
        "......OOyyooSSO.",
        "....OOyoooSSKSO.",
        "...OyyoSSKSSSKO.",
        "..OyoSKSSSKSSDO.",
        "..OoSSSKSSSKSDq.",
        ".OoSKSSSKSSSDq..",
        ".OSSSKSSSKSDq...",
        ".OSSSSKSSSDQq...",
        ".XDSSSSKDDQq....",
        "..XQDDDQQqqo....",
        "...qqqqq...o....",
        "...........z....",
        "................",
    ],
    "fruit_loaf": [
        "................",
        "................",
        "................",
        "...cccccccc.....",
        "..aLLLaLLLacc...",
        ".aLCacLCacLcuca.",
        ".aLacLLalLcCCuuc",
        "aLalLLallcuCmMCc",
        "allllalllcCGgCuc",
        "alallaalacCuCCuc",
        "caalaaaaacCMCGgc",
        "caaaaacaccuRChuc",
        ".ccaaaccccuuuuc.",
        "..cccccccccccc..",
        "................",
        "................",
    ],
    "feast": [
        "................",
        "................",
        "................",
        "...dddd..cccc...",
        ".ddMERddcCaCCc..",
        ".drRRMRdcalaCMc.",
        "..brrrbdcallCGc.",
        ".cddbbdccOyyoOc.",
        "cYGdddGOyoSKSOGc",
        "gYYccGOoSKSSDqGc",
        "gYGccOSKSSDqqYgc",
        ".gGccXXXqqYGGgc.",
        "..cgggGGGgggcc..",
        "...cccccccccc...",
        "................",
        "................",
    ],
    "lunch_box": [
        "................",
        "................",
        ".....dddddd.....",
        "....drbbbbbw....",
        "....bdw..wdw....",
        ".nnnnnnnnnnnnnn.",
        "nTWWTTTTTTTTTIIn",
        "nTTIIInhhNIIIINx",
        "xnnnnnhHYhxxxxxx",
        "nITTTNhYGhIIINNx",
        "nITIIINhhNIIINnx",
        "nIIIIIIIIIIINNnx",
        "nNIIINNNNNNNNNnx",
        "xNNNNnnnnnnnnnnx",
        ".xxxxxxxxxxxxxx.",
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
    return ImageColor.getrgb(PAL[ch])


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
