#!/usr/bin/env python3
"""Draws the Unstuck Block from scratch: light grey concrete with a caution-tape band and a small hourglass,
and three later ages where cracks spread from the corners until the band itself tears.

    python3 tools/gen-unstuck-art.py
"""
import os
import random

from PIL import Image

TEX = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures", "block")

CONCRETE = (150, 152, 148)
EDGE_LIT = (168, 170, 166)
EDGE_DARK = (122, 124, 121)
YELLOW = (236, 190, 40)
YELLOW_DARK = (196, 150, 26)
BLACK = (34, 32, 30)
TAPE_SHADOW = (108, 110, 108)
GLASS = (70, 74, 78)
SAND = (236, 190, 40)
CRACK = (58, 58, 60)
CRACK_LIT = (176, 178, 174)

# Cracks by the age they first show at: (x, y) pixels, grown from the corners inward.
CRACKS = {
    1: [(2, 0), (2, 1), (3, 2), (3, 3), (4, 4), (7, 15), (7, 14), (6, 13), (6, 12)],
    2: [(5, 4), (6, 5), (2, 3), (1, 4), (7, 12), (8, 11), (9, 12), (9, 13), (15, 13), (14, 13), (14, 2), (13, 3), (13, 4)],
    3: [(6, 6), (7, 7), (7, 8), (8, 9), (8, 10), (9, 11), (12, 5), (12, 6), (11, 7), (0, 5), (4, 12), (3, 13), (3, 14),
        (2, 15), (5, 11), (4, 11), (14, 12), (15, 11), (10, 0), (10, 1), (11, 2)],
}


def base():
    rng = random.Random(20261207)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            d = rng.randint(-5, 5)
            c = CONCRETE
            if x == 0 or y == 0:
                c = EDGE_LIT
            if x == 15 or y == 15:
                c = EDGE_DARK
            im.putpixel((x, y), tuple(v + d for v in c) + (255,))
    # The tape: four rows of diagonal stripes, with a shadow line under it.
    for y in range(6, 10):
        for x in range(16):
            dark = ((x + y) // 2) % 2 == 0
            c = BLACK if dark else (YELLOW if y < 9 else YELLOW_DARK)
            im.putpixel((x, y), c + (255,))
    for x in range(16):
        im.putpixel((x, 10), TAPE_SHADOW + (255,))
    return im


def hourglass(im, ox, oy, sand_top):
    rows = ["ggg", "TTT", ".g.", "BBB", "ggg"]
    for dy, row in enumerate(rows):
        for dx, ch in enumerate(row):
            if ch == ".":
                continue
            c = GLASS if ch == "g" else (SAND if (ch == "T") == sand_top else CRACK_LIT)
            im.putpixel((ox + dx, oy + dy), c + (255,))


def main():
    for age in range(4):
        im = base()
        hourglass(im, 11, 11, sand_top=age < 2)
        for a in range(1, age + 1):
            for x, y in CRACKS[a]:
                if 10 <= x <= 14 and y >= 11:
                    continue  # the hourglass stays readable to the end
                im.putpixel((x, y), CRACK + (255,))
                # A lit pixel under each crack gives it depth on the concrete (not on the tape).
                if y + 1 < 16 and not 6 <= y + 1 <= 9 and (x, y + 1) not in sum((CRACKS[b] for b in range(1, age + 1)), []):
                    r, g, b, _ = im.getpixel((x, y + 1))
                    if (r, g, b) not in (GLASS, SAND):
                        im.putpixel((x, y + 1), tuple(min(255, v + 16) for v in (r, g, b)) + (255,))
        name = "unstuck_block.png" if age == 0 else f"unstuck_block_{age}.png"
        im.save(os.path.join(TEX, name))
        print("wrote", name)


if __name__ == "__main__":
    main()
