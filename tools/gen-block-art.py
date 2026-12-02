#!/usr/bin/env python3
"""Draws the four table blocks as one family: dark timber frames with brass fittings, each topped with what it was
crafted from. Claim table (cartography table + compass): a surveyor's table with a map and a compass. Market board
(sign + paper + ink): a four-sided notice kiosk with pinned price slips. Trading post (chest + barrel + paper): a
counter of strongboxes with a ledger and a pair of scales. Treaty table (lectern + feather + ink): a writing desk
with a scroll, two seals, an inkwell and a quill. Original art, drawn from scratch here; none is turned by a facing,
so none has a front that could point the wrong way.

    python3 tools/gen-block-art.py

Everything it writes is generated: edit this script, not the files.
"""
import json, os, random

from PIL import Image

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
A = os.path.join(ROOT, "src/main/resources/assets/dominion")
T = "dominion:block/"


def c(h):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def save(img, name):
    p = os.path.join(A, "textures/block", name + ".png"); os.makedirs(os.path.dirname(p), exist_ok=True); img.save(p)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2); f.write("\n")


WOOD = ["33241a", "443122", "55402b", "664d34", "775a3d"]     # dark timber, dark to light
BRASS = ["6e5214", "9a7620", "c89c30", "e8c450", "fbe88a"]
PARCH = ["a98a55", "d3ba7e", "ead9a8", "f6ecc8"]
INK = "5a4630"


def timber(seed, plank=4, vertical=False):
    """Planks with a darker seam between them, a lit top edge and a few grain streaks."""
    rng = random.Random(seed); img = Image.new("RGBA", (16, 16)); px = img.load()
    for y in range(16):
        row = y % plank
        for x in range(16):
            k = 2 + (1 if row == 0 else 0) - (2 if row == plank - 1 else 0)
            if rng.random() < 0.18: k -= 1
            if rng.random() < 0.08: k += 1
            k = max(0, min(4, k))
            px[(y, x) if vertical else (x, y)] = c(WOOD[k])
        # a butt joint somewhere along each plank
        if row == 1:
            j = rng.randrange(2, 14)
            for r in range(plank - 1):
                if y + r - 1 < 16 and y + r - 1 >= 0:
                    px[(y + r - 1, j) if vertical else (j, y + r - 1)] = c(WOOD[0])
    return img


def brass(seed):
    rng = random.Random(seed); img = Image.new("RGBA", (16, 16)); px = img.load()
    for y in range(16):
        for x in range(16):
            k = 2 + (1 if (x + y) % 5 == 0 else 0) - (1 if (x * 3 + y) % 7 == 0 else 0) + (1 if y % 8 == 0 else 0) - (1 if y % 8 == 7 else 0)
            px[x, y] = c(BRASS[max(0, min(4, k))])
    return img


def rect(px, x0, y0, x1, y1, col):
    for y in range(y0, y1):
        for x in range(x0, x1):
            px[x, y] = c(col)


def frame(px, x0, y0, x1, y1, col):
    for x in range(x0, x1):
        px[x, y0] = c(col); px[x, y1 - 1] = c(col)
    for y in range(y0, y1):
        px[x0, y] = c(col); px[x1 - 1, y] = c(col)


def paper(px, x0, y0, x1, y1, lines=True, pin=None):
    rect(px, x0, y0, x1, y1, PARCH[2]); frame(px, x0, y0, x1, y1, PARCH[0])
    for x in range(x0 + 1, x1 - 1):
        px[x, y0 + 1] = c(PARCH[3])
    if lines:
        for y in range(y0 + 2, y1 - 1, 2):
            for x in range(x0 + 1, x1 - 1 - ((y // 2) % 2)):
                px[x, y] = c(INK)
    if pin:
        px[(x0 + x1) // 2, y0] = c(pin)


def claim_table_top():
    """A map pinned to the table: sea, a coast, four coloured territories, and a brass corner at each corner."""
    img = timber(11); px = img.load()
    rect(px, 1, 1, 15, 15, PARCH[2]); frame(px, 1, 1, 15, 15, PARCH[0])
    sea, land, snow = "5d86b8", "8fb062", "e6ecee"
    for y in range(2, 14):
        for x in range(2, 14):
            d = (x - 7.5) ** 2 * 0.8 + (y - 8) ** 2
            if d < 27: px[x, y] = c(land)
            elif d < 33: px[x, y] = c(PARCH[3])
            else: px[x, y] = c(sea)
    for x, y in ((6, 3), (7, 3), (8, 3), (7, 4)): px[x, y] = c(snow)
    for (x0, y0, col) in ((4, 5, "e6194b"), (8, 5, "ffe119"), (5, 9, "f58231"), (9, 9, "911eb4")):
        frame(px, x0, y0, x0 + 3, y0 + 3, col)
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)): px[x, y] = c(BRASS[3])
    return img


def board_face():
    """A notice board: a timber frame around cork, with three pinned price slips."""
    img = timber(21); px = img.load()
    cork = ["6a4a2a", "74522e", "7e5a34"]
    rng = random.Random(5)
    for y in range(1, 15):
        for x in range(1, 15):
            px[x, y] = c(rng.choice(cork))
    paper(px, 2, 4, 7, 12, pin="c22a22"); paper(px, 8, 4, 14, 9, pin="3460b8"); paper(px, 8, 10, 14, 13, pin="e8c450")
    return img


def strongbox():
    """The counter's side: an iron-bound chest front with a brass lock."""
    img = timber(31, plank=5); px = img.load()
    iron = ["2c2c30", "4a4a50", "6a6a72"]
    for y in (0, 15):
        for x in range(16): px[x, y] = c(iron[1])
    for x in (0, 15, 5, 10):
        for y in range(16): px[x, y] = c(iron[1 if x in (0, 15) else 0])
    for x in range(16): px[x, 7] = c(iron[0])
    rect(px, 6, 5, 10, 10, BRASS[2]); frame(px, 6, 5, 10, 10, BRASS[0]); px[7, 6] = c(BRASS[4]); px[7, 8] = c("1a1410"); px[8, 8] = c("1a1410")
    return img


def counter_top():
    """The counter top: an open ledger, a few coins, and brass corners."""
    img = timber(41); px = img.load()
    frame(px, 0, 0, 16, 16, WOOD[0])
    paper(px, 2, 9, 8, 15); paper(px, 8, 9, 14, 15)
    for y in range(9, 15): px[8, y] = c(PARCH[0])
    for x, y in ((3, 2), (4, 3), (12, 2), (11, 3), (12, 4)):
        px[x, y] = c(BRASS[3]); px[x + 1, y] = c(BRASS[1])
    for x, y in ((0, 0), (15, 0), (0, 15), (15, 15)): px[x, y] = c(BRASS[3])
    return img


def desk_top():
    """The desk top: a green leather inlay with a gold line, and a treaty lying on it with its two seals."""
    img = timber(51); px = img.load()
    leather = ["24452e", "2e5a3a", "386c46"]
    rng = random.Random(9)
    for y in range(2, 14):
        for x in range(2, 14):
            px[x, y] = c(leather[1] if rng.random() > 0.25 else rng.choice(leather))
    frame(px, 2, 2, 14, 14, BRASS[2])
    paper(px, 4, 4, 11, 12)
    rect(px, 5, 9, 7, 11, "b8261c"); rect(px, 8, 9, 10, 11, "3460b8"); px[5, 9] = c("e2604e"); px[8, 9] = c("6f96e0")
    return img


def flat(hexes, seed):
    rng = random.Random(seed); img = Image.new("RGBA", (16, 16)); px = img.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = c(hexes[1] if rng.random() > 0.3 else rng.choice(hexes))
    return img


def box(frm, to, tex, faces="nsewud", uv=None, over=None):
    names = {"n": "north", "s": "south", "e": "east", "w": "west", "u": "up", "d": "down"}
    f = {}
    for k in faces:
        f[names[k]] = {"texture": "#" + tex, **({"uv": uv} if uv else {})}
    for k, v in (over or {}).items():
        f[names[k]] = v
    return {"from": frm, "to": to, "faces": f}


def model(name, textures, elements):
    write(os.path.join(A, "models/block", name + ".json"), {"parent": "minecraft:block/block", "ambientocclusion": False,
                                                            "textures": {k: T + v for k, v in textures.items()}, "elements": elements})


def legs(inset=1, top=10, size=2):
    out = []
    for x in (inset, 16 - inset - size):
        for z in (inset, 16 - inset - size):
            out.append(box([x, 0, z], [x + size, top, z + size], "timber_v"))
    return out


def main():
    save(timber(1), "table_timber"); save(timber(2, vertical=True), "table_timber_upright"); save(brass(3), "table_brass")
    save(flat(PARCH[1:], 4), "table_parchment"); save(flat(["141418", "1e1e24", "2a2a32"], 6), "table_iron")
    save(claim_table_top(), "claim_table_top"); save(board_face(), "market_board_face"); save(strongbox(), "trading_post_side")
    save(counter_top(), "trading_post_top"); save(desk_top(), "treaty_table_top")
    base = {"particle": "table_timber", "timber": "table_timber", "timber_v": "table_timber_upright", "brass": "table_brass", "parchment": "table_parchment", "iron": "table_iron"}

    # Claim table: four legs, an apron, a wide top with the map, a brass compass and a rolled chart.
    model("claim_table", {**base, "top": "claim_table_top"},
          legs() + [box([1, 10, 1], [15, 12, 15], "timber"),
                    box([0, 12, 0], [16, 14, 16], "timber", over={"u": {"texture": "#top"}}),
                    box([11, 14, 2], [14, 15, 5], "brass"), box([12, 15, 3], [13, 15.5, 4], "iron", "nsewu"),
                    box([2, 14, 11.5], [10, 15.5, 13], "parchment"), box([1.5, 14.25, 11.75], [2, 15.25, 12.75], "brass", "nswud"), box([10, 14.25, 11.75], [10.5, 15.25, 12.75], "brass", "nseud")])
    # Market board: a post, a four-sided board of slips, and a little roof.
    face = {"texture": "#face", "uv": [1, 3, 15, 13]}
    model("market_board", {**base, "face": "market_board_face"},
          [box([6, 0, 6], [10, 4, 10], "timber_v"), box([4, 0, 4], [12, 1, 12], "timber"),
           box([1, 4, 1], [15, 14, 15], "timber", over={"n": face, "s": face, "e": face, "w": face}),
           box([0, 14, 0], [16, 15, 16], "timber"), box([2, 15, 2], [14, 16, 14], "timber"),
           box([0, 13.5, 0], [1, 14, 1], "brass"), box([15, 13.5, 0], [16, 14, 1], "brass"), box([0, 13.5, 15], [1, 14, 16], "brass"), box([15, 13.5, 15], [16, 14, 16], "brass")])
    # Trading post: a counter of strongboxes, a top with a ledger, and a pair of brass scales.
    side = {"texture": "#side", "uv": [0, 2.5, 16, 13.5]}
    model("trading_post", {**base, "side": "trading_post_side", "top": "trading_post_top"},
          [box([1, 0, 1], [15, 11, 15], "timber", over={"n": side, "s": side, "e": side, "w": side}),
           box([0, 11, 0], [16, 13, 16], "timber", over={"u": {"texture": "#top"}}),
           box([7.5, 13, 3], [8.5, 16, 4], "brass"), box([3, 15, 3], [13, 15.5, 4], "brass"),
           box([2, 13.5, 2], [5, 14, 5], "brass"), box([11, 13.5, 2], [14, 14, 5], "brass"),
           box([3.25, 14, 3.25], [3.75, 15, 3.75], "iron", "nsew"), box([12.25, 14, 3.25], [12.75, 15, 3.75], "iron", "nsew")])
    # Treaty table: a trestle desk, a leather top with the treaty on it, an inkwell with a quill, and a spare scroll.
    model("treaty_table", {**base, "top": "treaty_table_top"},
          [box([1, 0, 2], [3, 11, 14], "timber_v"), box([13, 0, 2], [15, 11, 14], "timber_v"), box([3, 3, 7], [13, 5, 9], "timber"),
           box([0, 11, 1], [16, 13, 15], "timber", over={"u": {"texture": "#top", "uv": [0, 1, 16, 15]}}),
           box([12, 13, 2.5], [14, 14.5, 4.5], "iron"), box([12.75, 14.5, 3.25], [13.25, 16, 3.75], "parchment", "nsewu"),
           box([1.5, 13, 2.5], [3, 14.5, 9], "parchment"), box([1.75, 13.25, 2.25], [2.75, 14.25, 2.5], "brass", "nwsud"), box([1.75, 13.25, 9], [2.75, 14.25, 9.25], "brass", "nesud")])
    print("wrote the claim table, market board, trading post and treaty table")


if __name__ == "__main__":
    main()
