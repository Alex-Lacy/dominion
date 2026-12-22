#!/usr/bin/env python3
"""Draws the Sounding Boots' art from scratch, in the white whale's colours (tools/gen-keeper-texture.py).

Pale hide: a folded piece of the Keeper of the Sea's hide, bone white, scarred, grey along the back edge.
Sounding boots: tall boots of the pale hide itself, with a turned-down cuff, a dark leather ankle strap and sole,
and one stud the colour of its eyes. The worn layer uses only the boots' part of the humanoid armour sheet:
the lower eight rows of each leg and the sole.

    python3 tools/gen-sounding-art.py
"""
import os
import random

from PIL import Image

TEX = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures")
rng = random.Random(20261202)

PAL = {
    "o": (74, 78, 86),      # outline
    "W": (242, 240, 232),   # belly white
    "w": (222, 221, 214),   # white, shaded
    "g": (176, 178, 176),   # back grey
    "s": (120, 120, 120),   # scar
    "r": (150, 132, 130),   # old scar
    "L": (124, 84, 50),     # leather, lit
    "l": (96, 62, 36),      # leather
    "d": (62, 40, 24),      # leather, dark
    "e": (190, 255, 245),   # eye stud
    "k": (44, 30, 20),      # sole
}


def draw(rows, path, jitter=3):
    im = Image.new("RGBA", (len(rows[0]), len(rows)), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == ".":
                continue
            d = 0 if ch in "oe" else rng.randint(-jitter, jitter)
            im.putpixel((x, y), tuple(max(0, min(255, c + d)) for c in PAL[ch]) + (255,))
    im.save(os.path.join(TEX, path))
    print("wrote", path)


draw(["................",
      "..ooo....ooo....",
      ".oggwo..owWWo...",
      ".ogwWWooWWWWoo..",
      "..owWWWWsWWWWWo.",
      "..ogWWWWWsWWWWo.",
      ".ogwWWrWWWsWWo..",
      ".ogwWWWrWWWWWo..",
      ".ogwWWWWrWWWsWo.",
      "..owWWWWWWsWWWWo",
      "..owwWWsWWWsWWwo",
      ".oowWWWWsWWWWwo.",
      ".owwWoowWWWwooo.",
      ".owwo..owwwo....",
      "..oo....ooo.....",
      "................"], "item/pale_hide.png")

# The boots are drawn in flat steps of light and shade, like vanilla's armour, so they take no random noise.
# Item: a mirrored pair, toes out. Tall hide boots with a turned-down cuff, a leather ankle strap and sole,
# and one stud the colour of the whale's eyes on each strap. Light falls from the upper left on both.
LEFT = ["........",
        "...ooo..",
        "..oWWwo.",
        "..oWwgo.",
        "...oWgo.",
        "...oWwo.",
        "...oswo.",
        "...oWso.",
        "..dLLed.",
        ".oWWWwo.",
        "oWWWwgo.",
        "ddddddd.",
        "........",
        "........",
        "........",
        "........"]
RIGHT = ["........",
         "..ooo...",
         ".oWWwo..",
         ".oWwgo..",
         ".oWgo...",
         ".oWwo...",
         ".osWo...",
         ".oWwo...",
         ".deLLd..",
         ".oWWwgo.",
         ".oWWWwgo",
         ".ddddddd",
         "........",
         "........",
         "........",
         "........"]
draw([a + b for a, b in zip(LEFT, RIGHT)], "item/sounding_boots.png", jitter=0)

# Worn: a 64 x 32 humanoid armour sheet. The leg box is at (0, 16), 4 x 12 x 4: its sole is the face at x 8..11,
# y 16..19, and its four sides run x 0..15, y 20..31. The boots use the lower eight rows of the sides, two more
# than vanilla's, with a shaped top edge: a notch at the front of the cuff and a pull tab up the back.
# White belly hide faces forward and the grey of the whale's back runs down the heel. The strap climbs from the
# instep to the heel, and its stud sits on the outer side only, so the pair never shows two lamps from the front.
sheet = [["."] * 64 for _ in range(32)]
for y in range(16, 20):
    for x in range(8, 12):
        sheet[y][x] = "k"
#        outer   front   inner   back
sides = ["g..." "...." "...g" "gwwg",
         "wW.." "...." "..Ww" "gwwg",
         "wWsW" "WWWW" "WWWw" "gwwg",
         "gwWs" "wwww" "WWwg" "gggg",
         "LLeW" "gWWW" "WLLL" "LLLL",
         "dLwW" "WgWW" "WwLd" "dLLd",
         "dLwW" "WWgW" "WwLd" "dLLd",
         "kkkk" "kkkk" "kkkk" "kkkk"]
for i, row in enumerate(sides):
    for x, ch in enumerate(row):
        sheet[24 + i][x] = ch
draw(["".join(r) for r in sheet], "entity/equipment/humanoid/sounding.png", jitter=0)
