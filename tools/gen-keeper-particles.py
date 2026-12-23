#!/usr/bin/env python3
"""Draws the Keeper of the Sea's particle sprites (8 x 8 each), from scratch, in the white whale's colours.

sea_foam_0..4: a clot of foam that spreads and breaks up. sea_spray_0..3: a white droplet that flattens as it
lands. spout_mist_0..5: a puff of mist thinning out (drawn last frame first, as the game plays cloud sprites).
song_ripple_0..3: a pale arc of sound that widens and fades.

    python3 tools/gen-keeper-particles.py
"""
import math
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "dominion", "textures", "particle")
WHITE, PALE, GREY, EYE = (250, 250, 246), (228, 236, 236), (190, 204, 208), (190, 255, 245)
rng = random.Random(20261205)
os.makedirs(OUT, exist_ok=True)


def save(name, i, pix):
    im = Image.new("RGBA", (8, 8), (0, 0, 0, 0))
    for (x, y), c in pix.items():
        if 0 <= x < 8 and 0 <= y < 8:
            im.putpixel((x, y), c)
    im.save(os.path.join(OUT, "%s_%d.png" % (name, i)))


# Foam: a ring of flecks whose radius grows while flecks drop out.
for i in range(5):
    pix, r = {}, 0.8 + i * 0.65
    for k in range(12):
        if rng.random() < i * 0.16:
            continue
        a = k * math.pi / 6 + rng.random() * 0.3
        x, y = int(round(3.5 + math.cos(a) * r)), int(round(3.5 + math.sin(a) * r))
        pix[(x, y)] = rng.choice([WHITE, WHITE, PALE]) + (255 - i * 30,)
    if i < 2:
        for x, y in ((3, 3), (4, 3), (3, 4), (4, 4)):
            pix[(x, y)] = (WHITE if i == 0 else PALE) + (255,)
    save("sea_foam", i, pix)

# Spray: a droplet, then flatter and wider, then a few specks.
SPRAY = [{(3, 2): WHITE, (4, 2): WHITE, (3, 3): WHITE, (4, 3): PALE, (3, 4): PALE, (4, 4): GREY},
         {(2, 3): WHITE, (3, 3): WHITE, (4, 3): WHITE, (5, 3): PALE, (3, 4): PALE, (4, 4): GREY},
         {(1, 4): PALE, (2, 4): WHITE, (3, 4): WHITE, (4, 4): WHITE, (5, 4): PALE, (6, 4): GREY},
         {(1, 4): PALE, (3, 5): WHITE, (6, 4): PALE, (4, 3): GREY}]
for i, frame in enumerate(SPRAY):
    save("sea_spray", i, {p: c + (255,) for p, c in frame.items()})

# Mist: a round puff; the game plays cloud frames from the last to the first, so 0 is the thinnest.
for i in range(6):
    pix, r, keep = {}, 1.2 + i * 0.5, 0.35 + i * 0.13
    for x in range(8):
        for y in range(8):
            d = math.hypot(x - 3.5, y - 3.5)
            if d <= r and rng.random() < keep:
                pix[(x, y)] = (WHITE if d < r * 0.6 else PALE) + (int(110 + i * 25),)
    save("spout_mist", i, pix)

# Song: an arc, pale with the colour of its eyes at the crest, widening and thinning.
for i in range(4):
    pix, r = {}, 2.0 + i * 0.8
    for k in range(-5, 6):
        a = -math.pi / 2 + k * 0.22
        x, y = int(round(3.5 + math.cos(a) * r)), int(round(6.0 + math.sin(a) * r))
        if i == 3 and k % 2:
            continue
        pix[(x, y)] = (EYE if abs(k) < 2 else WHITE if abs(k) < 4 else PALE) + (255 - i * 45,)
    save("song_ripple", i, pix)
# Song crest, unwrapped over four segments. A cool lip, a broken band of
# reflected light and a continuous pearl edge along the top of the wave.
crest = Image.new("RGB", (32, 8), EYE)
for x in range(32):
    highlight = (3, 4, 5, 4, 3, 2, 2, 3, 4, 4, 3, 2, 3, 4, 3, 3)[x // 2]
    for y in range(8):
        color = (95, 187, 213) if y == 0 else (142, 222, 236) if y < highlight else EYE
        if y >= highlight + 1:
            color = WHITE
        crest.putpixel((x, y), color)
crest.save(os.path.join(OUT, "..", "entity", "song_crest.png"))
print("wrote the keeper's particle sprites")
