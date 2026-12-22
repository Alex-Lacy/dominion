#!/usr/bin/env python3
"""Draws the Sounding Boots' art from scratch, in the white whale's colours.

Pale hide: a folded piece of the Keeper of the Sea's hide, bone white, scarred, grey along the back edge.
Sounding boots: scarred hide with a folded cuff, leather ankle strap and sole.
The worn layer uses only the boots' part of the humanoid armour sheet: the lower seven rows of each leg and the sole.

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
    "d": (62, 40, 24),      # leather, dark
    "k": (44, 30, 20),      # sole
}


def draw(rows, path, jitter=3):
    im = Image.new("RGBA", (len(rows[0]), len(rows)), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == ".":
                continue
            d = 0 if not jitter or ch == "o" else rng.randint(-jitter, jitter)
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

# Outward-facing toes. Mirror the shape but light both boots from the upper left.
draw(["................",
      "................",
      ".oooooo..oooooo.",
      ".oWWWgo..oWWwgo.",
      ".ogwwgo..ogwwgo.",
      "..orWgo..oWgro..",
      "..oWrgo..oWrgo..",
      "..oWWgd..dWwgo..",
      "..dWLdd..ddLgd..",
      "..dLdgo..oWdLd..",
      ".oodWgo..oWwdoo.",
      ".oWWwgo..oWWwgo.",
      ".owwgdd..ddwggo.",
      ".kkkkk....kkkkk.",
      "................",
      "................"], "item/sounding_boots.png", jitter=0)

# The 4 x 12 x 4 leg starts at (0, 16). Wrap the strap up towards the heel.
sheet = [["."] * 64 for _ in range(32)]
for y in range(16, 20):
    sheet[y][8:12] = "kkkk"

#        outer   front   inner   back
sides = [
    "..Ww" "WWw." "...." "....",
    "wWWr" "wWWg" "wwgg" "gWWw",
    "gwrg" "gWwg" "WWgg" "gwWg",
    "dLww" "wWLd" "LLLd" "dLLd",
    "gwLL" "LdWg" "wwgg" "gLLg",
    "ggwW" "WWWg" "wggg" "gwwg",
    "dddd" "dddd" "dddd" "dddd",
]
for y, row in enumerate(sides, start=25):
    sheet[y][:16] = row
draw(["".join(r) for r in sheet], "entity/equipment/humanoid/sounding.png", jitter=0)
