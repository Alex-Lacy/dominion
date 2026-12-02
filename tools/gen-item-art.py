#!/usr/bin/env python3
"""Draws Dominion's own item and block art that used to borrow vanilla's: the land deed, the treaty, the siege
camp block (a tent to match its item) and one spawn egg per token mob. Original art, drawn from scratch here.

    python3 tools/gen-item-art.py

Everything it writes is generated: edit this script, not the files.
"""
import json, os, sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import token_looks

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
A = os.path.join(ROOT, "src/main/resources/assets/dominion")


def rgb(h):
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)


def paint(rows, pal, path):
    """A sprite from rows of one-character colour keys ('.' is clear)."""
    h, w = len(rows), len(rows[0])
    assert all(len(r) == w for r in rows), [len(r) for r in rows]
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0)); px = img.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                px[x, y] = rgb(pal[ch])
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    return img


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2); f.write("\n")


PARCH = {"o": "6b5230", "q": "a98a55", "p": "d3ba7e", "P": "ead9a8", "W": "f6ecc8", "i": "6a5236",
         "r": "7d1414", "R": "b8261c", "h": "e2604e", "b": "1e3a78", "B": "3460b8", "c": "6f96e0", "g": "8a6a1c", "G": "d8a830", "Y": "f6dc78"}

# A sheet of parchment with lines of writing and a red wax seal on a ribbon.
LAND_DEED = [
    "................",
    "..oooooooooo....",
    ".oWWPPPPPPPPo...",
    ".oWPPPPPPPPPpo..",
    ".oPiiiiiiiPPpo..",
    ".oPPPPPPPPPPpo..",
    ".oPiiiiiiPPPpo..",
    ".oPPPPPPPPPPpo..",
    ".oPiiiiiiiPPpo..",
    ".oPPPPPPPPPPpo..",
    ".oPiiiiPPrrrpo..",
    ".oPPPPPPrRhRr...",
    ".oPppppprRRRr...",
    "..ooooooorrrRr..",
    ".........Rr.Rr..",
    ".........r...r..",
]

# A scroll hanging from its roller, with the two signers' seals at the foot: one red, one blue.
TREATY = [
    "................",
    ".oooooooooooooo.",
    "oqPWWWWWWWWWWPqo",
    "oqpPPPPPPPPPPpqo",
    ".oooooooooooooo.",
    "...oPPPPPPPPo...",
    "...oPiiiiiiPo...",
    "...oPPPPPPPPo...",
    "...oPiiiiPPPo...",
    "...oPPPPPPPPo...",
    "...oPiiiiiPPo...",
    "...oPrrPPbbPo...",
    "...orRhrbBcbo...",
    "...orRRrbBBbo...",
    "....rrrrbbbb....",
    "................",
]

EGG = [  # 1 outline, 2 lit, 3 body, 4 shade, s spot
    "................",
    "......1111......",
    ".....122331.....",
    "....12233331....",
    "....1233s3341...",
    "...1223333s341..",
    "...123s3333341..",
    "...12333333341..",
    "...1233s33s341..",
    "...13333333441..",
    "...133s3333441..",
    "....1333s3441...",
    "....13334441....",
    ".....144441.....",
    "......1111......",
    "................",
]


def mix(a, b, t):
    return "%02x%02x%02x" % tuple(int(round(int(a[i:i + 2], 16) * (1 - t) + int(b[i:i + 2], 16) * t)) for i in (0, 2, 4))


def egg_colours(ops, tint):
    """Body and spot colours from a token's look: its first colour group and its first speckle (or second group)."""
    groups = list(ops["groups"].values())

    def mid(op):
        kind, arg = op
        if kind == "tint":
            return mix(arg, "ffffff", 0.15)
        stops = arg.split(",")
        return stops[len(stops) // 2]
    body = mid(groups[0]) if groups else tint
    spot = None
    for g, col, pm, shape in ops["speckle"]:
        spot = col; break
    if spot is None and len(groups) > 1:
        spot = mid(groups[1])
    if spot is None:
        spot = mix(body, "000000", 0.45)
    if sum(abs(int(body[i:i + 2], 16) - int(spot[i:i + 2], 16)) for i in (0, 2, 4)) < 90:   # too close to see: darken or lighten it
        spot = mix(spot, "000000" if sum(int(body[i:i + 2], 16) for i in (0, 2, 4)) > 380 else "ffffff", 0.5)
    return body, spot


def spawn_eggs():
    looks = token_looks.parse(os.path.join(A, "token_looks.txt"))
    tints = {}
    for line in open(os.path.join(ROOT, "src/main/resources/data/dominion/token_mobs/token_mobs.txt")):
        f = line.split()
        if f and f[0] == "token":
            tints[f[1]] = f[4]
    for tid, (base, ops) in looks.items():
        body, spot = egg_colours(ops, tints.get(tid, "808080"))
        pal = {"1": mix(body, "000000", 0.62), "2": mix(body, "ffffff", 0.35), "3": body, "4": mix(body, "000000", 0.28), "s": spot}
        paint(EGG, pal, os.path.join(A, "textures/item/spawn_egg", tid + ".png"))
        write(os.path.join(A, "models/item", tid + "_spawn_egg.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "dominion:item/spawn_egg/" + tid}})
        write(os.path.join(A, "items", tid + "_spawn_egg.json"), {"model": {"type": "minecraft:model", "model": "dominion:item/" + tid + "_spawn_egg"}})
    return len(looks)


# ----- the siege camp block: a ridge tent, a pennant on a pole, a small fire and a supply crate -----

CANVAS = {"a": "8f8672", "b": "c9c2ad", "c": "e4dfcc", "d": "f3f0e2", "k": "3a3128", "n": "5e5142"}
TENT_SIDE = [   # canvas with a seam every four pixels and a darker hem
    "ddcdddcdddcdddcd",
    "dccdccddccdcdccd",
    "ccdccccdcccdcccc",
    "bcccbcccbcccbccc",
    "ddcdddcdddcdddcd",
    "dccdccddccdcdccd",
    "ccdccccdcccdcccc",
    "bcccbcccbcccbccc",
    "ddcdddcdddcdddcd",
    "dccdccddccdcdccd",
    "ccdccccdcccdcccc",
    "bcccbcccbcccbccc",
    "ccdccdccdcccdccd",
    "cccbcccccbcccccb",
    "bbabbbabbbabbbab",
    "aaaaaaaaaaaaaaaa",
]
TENT_FRONT = [  # the same canvas with the door flap open in the middle: dark inside, a flap tied back each side
    "ddcdddcdddcdddcd",
    "dccdccddccdcdccd",
    "ccdccccdcccdcccc",
    "bcccbcccbcccbccc",
    "ddcdddcbbcdddcdd",
    "dccdccbkkbcdcdcd",
    "ccdcccbkkbccdccc",
    "bcccbbnkknbbcccb",
    "ddcddbnkknbcddcd",
    "dccdcbnkknbccdcd",
    "ccdcbnkkkknbdccc",
    "bcccbnkkkknbcccb",
    "ccdbnkkkkkknbccd",
    "cccbnkkkkkknbccb",
    "bbabnkkkkkknbabb",
    "aaaankkkkkknaaaa",
]
PARTS_PAL = {"w": "5a4028", "W": "7a5a38", "x": "9a7646", "r": "8e1a16", "R": "c22a22", "h": "e2584a", "e": "c8480e", "E": "f09018", "Y": "ffe060",
             "k": "2a2420", "c": "8a6a3c", "C": "b08a52", "i": "5a5a60"}
PARTS = [   # quadrants: wood (top left), pennant red (top right), embers (bottom left), crate (bottom right)
    "WxWwWxWwhRRRRRRr",
    "WxWwWxWwhRRRRRRr",
    "WWxwWWxwRRhRRRrr",
    "wxWwwxWwRRRRRRRr",
    "WxWwWxWwRRRRhRrr",
    "WxWWWxWwRhRRRRRr",
    "WWxwWWxwRRRRRRrr",
    "wxWwwxWwrrrrrrrr",
    "kkekkekkiCCCCCCi",
    "keEeeEekCcCCCCcC",
    "eEYEEYEeCCcCCcCC",
    "kEYYYYEkiiiiiiii",
    "eEYYYYEeCCCccCCC",
    "kEEYYEEkCCcCCcCC",
    "keEEEEekCcCCCCcC",
    "kkekkekkiccccccI".replace("I", "i"),
]


def box(frm, to, faces):
    return {"from": frm, "to": to, "faces": faces}


def all_faces(tex, uv=None, skip=""):
    out = {}
    for f in ("down", "up", "north", "south", "west", "east"):
        if f[0] in skip:
            continue
        out[f] = {"texture": tex, **({"uv": uv} if uv else {})}
    return out


def siege_camp():
    paint(TENT_SIDE, CANVAS, os.path.join(A, "textures/block/siege_camp_canvas.png"))
    paint(TENT_FRONT, CANVAS, os.path.join(A, "textures/block/siege_camp_front.png"))
    paint(PARTS, PARTS_PAL, os.path.join(A, "textures/block/siege_camp_parts.png"))
    WOOD, RED, FIRE, CRATE = [0, 0, 8, 8], [8, 0, 16, 8], [0, 8, 8, 16], [8, 8, 16, 16]
    els = []
    # the tent: six stepped layers narrowing to the ridge, which runs north to south; open at both ends
    for (x0, x1, y0, y1) in ((0.5, 15.5, 0, 2), (1.75, 14.25, 2, 4), (3, 13, 4, 6), (4.25, 11.75, 6, 8), (5.5, 10.5, 8, 10), (6.75, 9.25, 10, 12)):
        front = {"texture": "#front", "uv": [x0, 16 - y1, x1, 16 - y0]}
        faces = {"up": {"texture": "#canvas"}, "north": dict(front), "south": dict(front), "west": {"texture": "#canvas"}, "east": {"texture": "#canvas"}}
        if y0 == 0:
            faces["down"] = {"texture": "#canvas", "cullface": "down"}
        els.append(box([x0, y0, 2.5], [x1, y1, 13.5], faces))
    # the ridge pole pokes out at both ends
    els.append(box([7.5, 11, 1.5], [8.5, 12, 14.5], all_faces("#parts", [0, 0, 8, 1])))
    # the pole behind the tent and its pennant
    els.append(box([7.5, 0, 14.5], [8.5, 16, 15.5], all_faces("#parts", [1, 0, 2, 8])))
    els.append(box([8.5, 12.5, 14.9], [13.5, 16, 15.1], {"north": {"texture": "#parts", "uv": RED}, "south": {"texture": "#parts", "uv": RED},
                                                    "up": {"texture": "#parts", "uv": [8, 7, 16, 8]}, "down": {"texture": "#parts", "uv": [8, 7, 16, 8]}, "east": {"texture": "#parts", "uv": [15, 0, 16, 8]}}))
    # the fire in front of the door: crossed logs with embers on top
    els.append(box([1, 0, 0.25], [5, 1, 1.0], all_faces("#parts", [0, 0, 5, 1])))
    els.append(box([1, 0, 1.25], [5, 1, 2.0], all_faces("#parts", [0, 2, 5, 3])))
    els.append(box([1.75, 1, 0.5], [4.25, 2.5, 1.75], all_faces("#parts", [1, 9, 7, 15], skip="d")))
    # the supply crate beside the tent
    els.append(box([11.5, 0, 0], [14.5, 3, 2.25], {**all_faces("#parts", CRATE), "down": {"texture": "#parts", "uv": CRATE, "cullface": "down"}}))
    model = {"parent": "minecraft:block/block", "ambientocclusion": False,
             "textures": {"particle": "dominion:block/siege_camp_canvas", "canvas": "dominion:block/siege_camp_canvas", "front": "dominion:block/siege_camp_front", "parts": "dominion:block/siege_camp_parts"},
             "elements": els}
    write(os.path.join(A, "models/block/siege_camp.json"), model)
    write(os.path.join(A, "blockstates/siege_camp.json"), {"variants": {"": {"model": "dominion:block/siege_camp"}}})


def main():
    paint(LAND_DEED, PARCH, os.path.join(A, "textures/item/land_deed.png"))
    paint(TREATY, PARCH, os.path.join(A, "textures/item/treaty.png"))
    write(os.path.join(A, "models/item/land_deed.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "dominion:item/land_deed"}})
    write(os.path.join(A, "models/item/treaty.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "dominion:item/treaty"}})
    siege_camp()
    n = spawn_eggs()
    print("wrote the land deed, the treaty, the siege camp block and %d spawn eggs" % n)


if __name__ == "__main__":
    main()
