"""Contact sheets for Dominion's visual review. Run: MC_JAR_DIR=<unpacked client jar> python3 tools/review/sheets.py <out dir> [sheet ...]"""
import colorsys, json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import *
from mobs import *

BG = (38, 40, 46); INK = (225, 228, 232); DIM = (150, 155, 165); KEY = (58, 62, 70)
DAY_BG = (126, 168, 214); NIGHT_BG = (10, 12, 22)
NIGHT = np.array([0.30, 0.32, 0.44])     # roughly how the game darkens a mob under moonlight at default brightness


def font(size, bold=False):
    try:
        return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf" % ("-Bold" if bold else ""), size)
    except OSError:
        return ImageFont.load_default()


def grid_sheet(cells, cols, cell, title, path, label_h=30, sub=None):
    """cells: (label, image) or (label, image, label colour)."""
    rows = (len(cells) + cols - 1) // cols
    head = 44 + (18 if sub else 0)
    out = Image.new("RGB", (cols * cell[0] + 12, head + rows * (cell[1] + label_h) + 8), BG); d = ImageDraw.Draw(out)
    d.text((12, 10), title, fill=INK, font=font(20, True))
    if sub:
        d.text((12, 38), sub, fill=DIM, font=font(12))
    for i, c in enumerate(cells):
        label, im = c[0], c[1]
        x = 6 + (i % cols) * cell[0]; y = head + (i // cols) * (cell[1] + label_h)
        if im is not None:
            out.paste(im, (x + (cell[0] - im.size[0]) // 2, y + (cell[1] - im.size[1]) // 2))
        for k, line in enumerate(label.split("\n")):
            d.text((x + 4, y + cell[1] + 2 + k * 13), line, fill=c[2] if len(c) > 2 and k == 0 else (INK if k == 0 else DIM), font=font(11))
    out.save(path); print("wrote", path)
    return out


def glow(a, eyes):
    """Lay a glow-layer render (black but for the eyes) over a darkened one: glowing texels ignore the light."""
    if eyes is None:
        return a
    e = np.asarray(eyes).astype(float)
    lit = e.sum(axis=2) > 40
    e = e / max(1.0, e[lit].max() if lit.any() else 1.0) * 255  # undo the face shading: full brightness
    a[lit] = np.maximum(a[lit], e[lit])
    return a


def on_backdrop(im, bg, mult=None, eyes=None):
    """Swap the render's key background for a backdrop, optionally darkening the subject (night)."""
    a = np.asarray(im).astype(float)
    mask = (np.abs(a - np.array(KEY)).sum(axis=2) < 6)
    if mult is not None:
        a = glow(a * mult, eyes)
    a[mask] = bg
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))


def mob_shot(base, ops=None, tid="", scale=1.0, size=(150, 190), az=28, pitch=12, ppb=74, eyes=None):
    sc = Scene(); add_token(sc, base, ops, tid, scale=scale, eyes=eyes)
    return render(sc, ortho(az, pitch, (0, 1.0, 0), ppb, size), size, bg=KEY if eyes is None else (0, 0, 0), two_sided_light=False)


def tokens():
    """id -> (biome, base, scale, flags) from the mod's token table."""
    out = {}
    for line in open(os.path.join(ROOT, "src/main/resources/data/dominion/token_mobs/token_mobs.txt")):
        f = line.split()
        if not f or f[0] != "token":
            continue
        kv = dict(x.split("=", 1) for x in f[5:] if "=" in x)
        out[f[1]] = {"biome": f[2].split(":")[1], "base": f[3], "tint": f[4], "scale": float(kv.get("scale", 1)), "baby": kv.get("baby") == "true"}
    return out


FAMILY = {"zombie": "zombie kinds", "husk": "zombie kinds", "drowned": "zombie kinds", "skeleton": "skeleton kinds", "stray": "skeleton kinds",
          "bogged": "skeleton kinds", "creeper": "creepers", "spider": "spiders"}
BASES = ["zombie", "husk", "drowned", "skeleton", "stray", "bogged", "creeper", "spider"]


# ----- how different two mobs look (tenet 2) -----

def lab(rgb):
    c = np.asarray(rgb, float) / 255
    c = np.where(c > 0.04045, ((c + 0.055) / 1.055) ** 2.4, c / 12.92)
    m = np.array([[0.4124, 0.3576, 0.1805], [0.2126, 0.7152, 0.0722], [0.0193, 0.1192, 0.9505]])
    xyz = c @ m.T / np.array([0.95047, 1.0, 1.08883])
    f = np.where(xyz > 0.008856, np.cbrt(xyz), 7.787 * xyz + 16 / 116)
    return np.stack([116 * f[..., 1] - 16, 500 * (f[..., 0] - f[..., 1]), 200 * (f[..., 1] - f[..., 2])], -1)


def signature(im, mult=None, eyes=None):
    """Mean Lab colour of the mob in six horizontal bands of its silhouette, top to bottom."""
    a = np.asarray(im).astype(float)
    mask = ~(np.abs(a - np.array(KEY)).sum(axis=2) < 6)
    if mult is not None:
        a = glow(a * mult, eyes)
    ys = np.where(mask.any(axis=1))[0]
    y0, y1 = ys[0], ys[-1] + 1
    sig = []
    for k in range(6):
        ya, yb = y0 + (y1 - y0) * k // 6, y0 + (y1 - y0) * (k + 1) // 6
        px = a[ya:yb][mask[ya:yb]]
        sig.append(lab(px).mean(axis=0) if len(px) else np.zeros(3))
    return np.array(sig)


def delta(a, b):
    return float(np.linalg.norm(a - b, axis=1).mean())


def token_metrics(out):
    L = looks(); tk = tokens()
    shots = {b: mob_shot(b) for b in BASES}
    for tid, (base, ops) in L.items():
        shots[tid] = mob_shot(base, ops, tid)
    # The glow layer: every token but spiders (vanilla's red eyes) and babies.
    eyes = {tid: mob_shot(base, ops, tid, eyes=eye_colour(tk[tid]["biome"])) for tid, (base, ops) in L.items() if base in EYE_AT and not tk[tid]["baby"]}
    res = {}
    for light, mult in (("day", None), ("night", NIGHT)):
        sig = {k: signature(v, mult, eyes.get(k)) for k, v in shots.items()}
        rows = {}
        for tid, (base, ops) in L.items():
            fam = [o for o in L if o != tid and FAMILY[L[o][0]] == FAMILY[base]]
            near = min(fam, key=lambda o: delta(sig[tid], sig[o])) if fam else None
            vans = [b for b in BASES if FAMILY[b] == FAMILY[base]]
            nv = min(vans, key=lambda b: delta(sig[tid], sig[b]))
            rows[tid] = {"nearest": near, "d_nearest": round(delta(sig[tid], sig[near]), 1) if near else None,
                         "nearest_vanilla": nv, "d_vanilla": round(delta(sig[tid], sig[nv]), 1)}
        res[light] = rows
    json.dump(res, open(os.path.join(out, "token-metrics.json"), "w"), indent=1)
    return res, shots, eyes


def verdict(d):
    return "fail" if d < 8 else "weak" if d < 14 else "pass"


VC = {"fail": (240, 110, 100), "weak": (240, 200, 90), "pass": (130, 210, 140)}


def token_sheets(out):
    L = looks(); tk = tokens()
    res, shots, eyes = token_metrics(out)
    for light, bg, mult in (("day", DAY_BG, None), ("night", NIGHT_BG, NIGHT)):
        cells = []
        for fam in ("zombie kinds", "skeleton kinds", "creepers", "spiders"):
            for b in BASES:
                if FAMILY[b] == fam:
                    cells.append(("vanilla " + b + "\n(for comparison)", on_backdrop(shots[b], bg, mult), DIM))
            for tid, (base, ops) in L.items():
                if FAMILY[base] != fam:
                    continue
                r = res[light][tid]
                worst = min(r["d_nearest"], r["d_vanilla"])
                who = r["nearest"] if r["d_nearest"] <= r["d_vanilla"] else "vanilla " + r["nearest_vanilla"]
                cells.append(("%s\n%.0f from %s" % (tid, worst, who.replace("vanilla ", "van. ")), on_backdrop(shots[tid], bg, mult, eyes.get(tid)), VC[verdict(worst)]))
            while len(cells) % 9:
                cells.append(("", None))
        grid_sheet(cells, 9, (150, 190), "Token mobs by body type, %s" % ("daylight" if light == "day" else "moonlight (approximate)"),
                   os.path.join(out, "03-token-mobs-%s.png" % light),
                   sub="All at the same size here. Number: colour difference to the most similar mob of the same body type (under 8 red: easily confused, 8 to 14 amber, over 14 green).")


# Blocks that make up each biome's look: what a token mob there should be drawn from (tenet 1).
BIOME_BLOCKS = {
    "snowy_plains": ["snow", "ice", "spruce_log"], "ice_spikes": ["packed_ice", "snow", "blue_ice"], "snowy_taiga": ["snow", "spruce_leaves", "spruce_log"],
    "grove": ["snow", "powder_snow", "spruce_log"], "snowy_slopes": ["snow", "powder_snow", "stone"], "frozen_peaks": ["packed_ice", "snow", "ice"],
    "jagged_peaks": ["stone", "snow", "calcite"], "taiga": ["spruce_log", "spruce_leaves", "podzol_top"], "old_growth_pine_taiga": ["podzol_top", "mossy_cobblestone", "spruce_log"],
    "old_growth_spruce_taiga": ["spruce_log", "podzol_top", "spruce_leaves"], "windswept_hills": ["grass_block_top", "stone", "snow"],
    "windswept_gravelly_hills": ["gravel", "stone", "andesite"], "windswept_forest": ["oak_leaves", "stone", "spruce_log"], "dappled_forest": ["oak_leaves", "birch_log", "grass_block_top"],
    "plains": ["grass_block_top", "hay_block_side", "oak_log"], "sunflower_plains": ["sunflower_front", "grass_block_top", "sunflower_back"], "forest": ["oak_log", "oak_leaves", "grass_block_top"],
    "flower_forest": ["allium", "dandelion", "poppy"], "birch_forest": ["birch_log", "birch_leaves", "grass_block_top"], "old_growth_birch_forest": ["birch_log", "birch_leaves", "podzol_top"],
    "dark_forest": ["dark_oak_log", "red_mushroom_block", "dark_oak_leaves"], "pale_garden": ["pale_oak_log", "pale_moss_block", "creaking_heart"],
    "meadow": ["grass_block_top", "cornflower", "oxeye_daisy"], "cherry_grove": ["cherry_leaves", "cherry_log", "pink_petals"], "stony_peaks": ["stone", "calcite", "granite"],
    "jungle": ["jungle_log", "jungle_leaves", "cocoa_stage2"], "sparse_jungle": ["jungle_log", "vine", "melon_side"], "bamboo_jungle": ["bamboo_stalk", "bamboo_large_leaves", "podzol_top"],
    "swamp": ["lily_pad", "oak_log", "mud"], "mangrove_swamp": ["mangrove_roots_side", "mud", "mangrove_leaves"], "desert": ["sand", "sandstone", "cactus_side"],
    "savanna": ["acacia_log", "acacia_leaves", "coarse_dirt"], "savanna_plateau": ["acacia_log", "coarse_dirt", "stone"], "windswept_savanna": ["coarse_dirt", "stone", "acacia_log"],
    "badlands": ["red_sand", "terracotta", "orange_terracotta"], "eroded_badlands": ["terracotta", "red_terracotta", "yellow_terracotta"], "wooded_badlands": ["coarse_dirt", "oak_log", "orange_terracotta"],
    "warm_ocean": ["fire_coral_block", "tube_coral_block", "sand"], "lukewarm_ocean": ["bubble_coral_block", "kelp", "sand"], "ocean": ["kelp", "gravel", "prismarine_bricks"],
    "cold_ocean": ["gravel", "kelp", "stone"], "frozen_ocean": ["ice", "packed_ice", "blue_ice"],
}
# Leaves, grass and vines ship grey and are coloured by the biome: the colours the game gives them (approximate).
FOLIAGE = {"oak_leaves": (89, 174, 48), "jungle_leaves": (48, 187, 11), "acacia_leaves": (174, 164, 42), "dark_oak_leaves": (89, 174, 48), "birch_leaves": (128, 167, 85),
           "spruce_leaves": (97, 153, 97), "mangrove_leaves": (146, 190, 25), "grass_block_top": (145, 189, 89), "vine": (48, 187, 11), "lily_pad": (32, 128, 48)}


def block_tex(name):
    t = texture("minecraft:block/" + name)
    t = t[:t.shape[1]].copy()
    if name in FOLIAGE:
        t[..., :3] *= np.array(FOLIAGE[name]) / 255
    return t


def swatch(name, k=3):
    t = block_tex(name)
    im = Image.fromarray(t.astype(np.uint8), "RGBA")
    bgc = Image.new("RGBA", im.size, (70, 74, 82, 255)); bgc.alpha_composite(im)
    return bgc.convert("RGB").resize((16 * k, 16 * k), Image.NEAREST)


def palette_distance(tex_rgba, names):
    """How far the mob's colours sit from its biome's blocks: mean, over the mob's pixels, of the Lab distance to the nearest block pixel."""
    ref = np.concatenate([block_tex(n).reshape(-1, 4) for n in names])
    ref = lab(ref[ref[:, 3] > 25][:, :3])
    px = tex_rgba.reshape(-1, 4); px = lab(px[px[:, 3] > 25][:, :3])
    if len(px) > 1500:
        px = px[:: len(px) // 1500]
    d = np.linalg.norm(px[:, None, :] - ref[None, :, :], axis=2).min(axis=1)
    return float(d.mean())


def biome_sheet(out):
    L = looks(); tk = tokens()
    cells = []; table = {}
    for tid, (base, ops) in L.items():
        info = tk[tid]; names = BIOME_BLOCKS[info["biome"]]
        shot = on_backdrop(mob_shot(base, ops, tid, size=(120, 170), ppb=66), (70, 74, 82))
        body, over = token_textures(base, ops, tid)
        d = palette_distance(body, names)
        dv = palette_distance(token_textures(base)[0], names)
        table[tid] = {"biome": info["biome"], "to_biome": round(d, 1), "vanilla_to_biome": round(dv, 1)}
        im = Image.new("RGB", (190, 170), (70, 74, 82)); im.paste(shot, (0, 0))
        for i, n in enumerate(names):
            im.paste(swatch(n), (130, 10 + i * 52))
        v = "pass" if d < 9 else "weak" if d < 13 else "fail"
        cells.append(("%s\n%s: %.0f (van. %.0f)" % (tid, info["biome"].replace("_", " ").replace("old growth", "o.g.").replace("windswept", "w."), d, dv), im, VC[v]))
    json.dump(table, open(os.path.join(out, "token-biome-fit.json"), "w"), indent=1)
    grid_sheet(cells, 7, (196, 170), "Token mobs beside their biome's own blocks", os.path.join(out, "04-token-mobs-vs-biome.png"),
               sub="Number: how far the mob's colours sit from those three blocks (lower is closer; under 9 green, 9 to 13 amber, over 13 red). In brackets, the plain vanilla mob for scale.")
    return table


def scale_sheet(out):
    """True relative sizes, including the scaled tokens, beside a player."""
    L = looks(); tk = tokens()
    sc = Scene()
    steve = arr(Image.open(os.path.join(VANILLA, "assets/minecraft/textures/entity/player/wide/steve.png")).convert("RGBA"))
    add_model(sc, humanoid(4, 4, split=True, arms_out=False, hat=True), steve, T(0, 0, 0))
    order = ["zombie", "gravel_zombie", "flint_zombie", "skeleton", "peak_stray", "creeper", "meadow_creeper", "pale_creeper", "spider", "pine_spider", "dust_spider"]
    x = 1.6; marks = [("player", 0)]
    for tid in order:
        if tid in L:
            base, ops = L[tid]; s = tk[tid]["scale"] * (0.5 if tk[tid]["baby"] else 1)
        else:
            base, ops, s = tid, None, 1.0
        w = 1.9 if base == "spider" else 1.1
        x += w * max(s, 0.6) / 2
        add_token(sc, base, ops, tid if tid in L else "", m=T(x, 0, 0), scale=s)
        marks.append((("vanilla " + tid) if tid not in L else "%s x%.2g%s" % (tid, tk[tid]["scale"], " baby" if tk[tid]["baby"] else ""), x))
        x += w * max(s, 0.6) / 2 + 0.35
    for bx in range(-1, int(x) + 2):
        add_block_model(sc, "minecraft:block/stone", (bx - 0.5, -1, -0.5))
    size = (1500, 300); ppb = 1500 / (x + 2.2)
    im = render(sc, ortho(0, 6, (x / 2 - 0.1, 1.0, 0), ppb, size), size, bg=(70, 74, 82), two_sided_light=False)
    d = ImageDraw.Draw(im)
    right = np.array([1.0, 0, 0])
    for i, (label, mx) in enumerate(marks):
        px = size[0] / 2 + ((np.array([mx, 0, 0]) - np.array([x / 2 - 0.1, 1.0, 0])) @ right) * ppb
        d.text((px - 34, 8 + (i % 2) * 14), label, fill=INK, font=font(11))
    out_im = Image.new("RGB", (size[0], size[1] + 40), BG); out_im.paste(im, (0, 40))
    ImageDraw.Draw(out_im).text((12, 10), "True sizes: scaled token mobs beside a player and their vanilla base (the baby is approximate)", fill=INK, font=font(18, True))
    out_im.save(os.path.join(out, "05-token-sizes.png")); print("wrote 05")


# ----- items, blocks, keepers, border -----

def item_icon(tex_ref, k=1):
    t = texture(tex_ref); t = t[:t.shape[1]]
    return Image.fromarray(t.astype(np.uint8), "RGBA").resize((16 * k, 16 * k), Image.NEAREST)


def block_icon(model, px=16, y=0):
    """The inventory view of a block (the game's gui transform: turned 225, tipped 30, at 0.625)."""
    sc = Scene(); add_block_model(sc, model, (0, 0, 0), y)
    big = render(sc, ortho(135, 30, (0.5, 0.5, 0.5), px * 0.625 * 8, (px * 8, px * 8)), (px * 8, px * 8), bg=KEY, two_sided_light=False)
    return big


def slot(icon16, k=1):
    """An icon in a hotbar slot, at k times true size."""
    s = Image.new("RGB", (20, 20), (139, 139, 139)); ImageDraw.Draw(s).rectangle((0, 0, 19, 19), outline=(55, 55, 55))
    s.paste(icon16.convert("RGB"), (2, 2), icon16 if icon16.mode == "RGBA" else None)
    return s.resize((20 * k, 20 * k), Image.NEAREST)


def keyed(im):
    a = np.asarray(im.convert("RGB")).astype(int)
    alpha = (np.abs(a - np.array(KEY)).sum(axis=2) >= 6).astype(np.uint8) * 255
    return Image.fromarray(np.dstack([a.astype(np.uint8), alpha]), "RGBA")


ITEMS = [("founding_stone", "dominion:item/founding_stone", None), ("outpost_stone", "dominion:item/outpost_stone", None), ("dowsing_rod", "dominion:item/dowsing_rod", None),
         ("siege_camp (item)", "dominion:item/siege_camp", "minecraft:item/campfire"), ("land_deed", "minecraft:item/paper", "minecraft:item/paper"), ("treaty", "minecraft:item/map", "minecraft:item/map"),
         ("any token spawn egg", "minecraft:item/zombie_spawn_egg", "minecraft:item/zombie_spawn_egg")]
BLOCKS = [("claim_table", ["lodestone", "cartography_table"]), ("founding_altar", ["lodestone", "enchanting_table"]), ("outpost_altar", ["lodestone", "end_stone_bricks"]),
          ("market_board", ["chiseled_bookshelf", "spruce_planks"]), ("trading_post", ["barrel", "fletching_table"]), ("treaty_table", ["lectern", "bookshelf"]), ("siege_camp", ["campfire"])]


def bmodel(name):
    return "minecraft:block/campfire" if name == "siege_camp" else "dominion:block/" + name


def items_sheet(out):
    cells = []
    for name, tex, same in ITEMS:
        ic = item_icon(tex)
        im = Image.new("RGB", (230, 150), BG)
        im.paste(slot(ic, 1), (10, 10)); im.paste(slot(ic, 2), (40, 10)); im.paste(ic.resize((128, 128), Image.NEAREST).convert("RGB"), (92, 10), ic.resize((128, 128), Image.NEAREST))
        cells.append((name + ("\nSTAND-IN: vanilla " + same.split("/")[1] if same else "\nown texture"), im, VC["fail"] if same else INK))
    for name, _ in BLOCKS:
        big = keyed(block_icon(bmodel(name)))
        ic = big.resize((16, 16), Image.LANCZOS)
        im = Image.new("RGB", (230, 150), BG)
        im.paste(slot(ic, 1), (10, 10)); im.paste(slot(ic, 2), (40, 10)); im.paste(big.convert("RGB"), (92, 10), big)
        cells.append((name + (" block\nSTAND-IN: vanilla campfire" if name == "siege_camp" else " block\nbuilt from vanilla textures"), im, VC["fail"] if name == "siege_camp" else VC["weak"]))
    grid_sheet(cells, 7, (236, 150), "Items and block icons: hotbar size, double, and enlarged", os.path.join(out, "01-items.png"))


def world_shot(sc, centre, ppb, size, az=30, pitch=24):
    return render(sc, ortho(az, pitch, centre, ppb, size), size, bg=(70, 74, 82), two_sided_light=False)


def blocks_sheet(out):
    cells = []
    for name, sources in BLOCKS:
        sc = Scene()
        for x in range(-1, len(sources) + 3):
            for z in range(-1, 2):
                add_block_model(sc, "minecraft:block/smooth_stone", (x, -1, z))
        add_block_model(sc, bmodel(name), (0, 0, 0)); add_block_model(sc, bmodel(name), (-1.5 - len(sources) + 0.0, 0, 0)) if False else None
        for i, s in enumerate(sources):
            add_block_model(sc, "minecraft:block/" + s, (1.6 + i * 1.25, 0, 0), 180 if s in ("lectern",) else 0)
        front = world_shot(sc, (1.4, 0.3, 0.5), 78, (400, 230), az=28)
        sc2 = Scene(); add_block_model(sc2, bmodel(name), (0, 0, 0))
        back = render(sc2, ortho(208, 24, (0.5, 0.5, 0.5), 78, (150, 230)), (150, 230), bg=(70, 74, 82), two_sided_light=False)
        im = Image.new("RGB", (556, 230), (70, 74, 82)); im.paste(front, (0, 0)); im.paste(back, (404, 0))
        cells.append(("%s, then vanilla %s; right: its other two sides" % (name, ", ".join(sources)), im))
    grid_sheet(cells, 2, (562, 230), "Blocks beside the vanilla blocks they borrow from", os.path.join(out, "02-blocks.png"), label_h=22)


def void_colour(t):
    """KeeperRenderers.voidColour on an RGBA float array."""
    out = t.copy(); v = t[..., :3].max(axis=2) / 255

    def lerp(a, b, f):
        a = np.array([(a >> 16) & 255, (a >> 8) & 255, a & 255], float); b = np.array([(b >> 16) & 255, (b >> 8) & 255, b & 255], float)
        f = np.clip(f, 0, 1)[..., None]
        return np.round(a + (b - a) * f)
    hi = lerp(0x9C8AD0, 0xE6DEFF, (v - 0.75) / 0.25); mid = lerp(0x1E1236, 0x4A2E7A, (v - 0.3) / 0.45); lo = lerp(0x040307, 0x1E1236, v / 0.3)
    out[..., :3] = np.where((v > 0.75)[..., None], hi, np.where((v > 0.3)[..., None], mid, lo))
    return out


def steve_at(sc, m):
    steve = arr(Image.open(os.path.join(VANILLA, "assets/minecraft/textures/entity/player/wide/steve.png")).convert("RGBA"))
    add_model(sc, humanoid(4, 4, split=True, arms_out=False, hat=True), steve, m)


def keepers_sheet(out):
    cells = []
    sea = arr(Image.open(os.path.join(ROOT, "src/main/resources/assets/dominion/textures/entity/keeper_of_the_sea.png")).convert("RGBA"))
    # the sea keeper at its real size beside a player and its brood
    S_SEA, S_BROOD = 4.6, 0.8
    sc = Scene()
    add_model(sc, sea_keeper(), sea, mul(T(0, 0, 0), S(S_SEA)))
    steve_at(sc, T(5, 0, 9.5)); add_model(sc, sea_keeper(), sea, mul(T(7, 0.4, 8), S(S_BROOD)), tint=(0xD2, 0xB4, 0xFF))
    im = render(sc, ortho(62, 12, (1.0, 2.6, -1.0), 27, (760, 330)), (760, 330), bg=(52, 92, 132), two_sided_light=False)
    cells.append(("Keeper of the Sea at true size (about 20 blocks), with a player and one of its brood at its nose", im))
    sc = Scene(); add_model(sc, sea_keeper(jaw=0.18 * DEG), sea, S(S_SEA))
    steve_at(sc, T(3.2, 0, 9.5))
    im = render(sc, ortho(14, 8, (0, 2.4, 6), 30, (380, 330)), (380, 330), bg=(52, 92, 132), two_sided_light=False)
    cells.append(("Head on, as it charges you", im))
    if out.endswith("#sea"):   # the sea keeper alone, with a flying pose: for a quick look at a new design
        sc = Scene(); add_model(sc, sea_keeper(wing=-0.45 * DEG, jaw=0.18 * DEG), sea, mul(T(0, 6, 0), S(S_SEA)))
        steve_at(sc, T(5, 0, 9.5))
        for x in range(-12, 13, 2):
            for z in range(-12, 13, 2):
                sc.box((x, -0.2, z), (x + 2, 0, z + 2), (70 + 6 * ((x + z) // 2 % 2), 120, 160))
        im = render(sc, ortho(50, 14, (0, 5.5, -1.0), 22, (760, 330)), (760, 330), bg=(150, 190, 235), two_sided_light=False)
        cells.append(("In the air, wings on the upstroke, over the sea with a player below", im))
        return grid_sheet(cells, 3, (766, 330), "Keeper of the Sea: the white whale", os.path.join(out[:-4], "batch7-sea-keeper.png"), label_h=22)
    sc = Scene(); add_model(sc, sea_keeper(), sea, S(S_SEA)); add_model(sc, sea_keeper(), sea, mul(T(0, 0, 0), R("y", 90), S(S_SEA)))
    sc = Scene(); add_model(sc, sea_keeper(), sea, mul(T(-14, 0, 6), R("y", 90), S(S_SEA))); add_model(sc, sea_keeper(), sea, mul(T(12, 0, -7), R("y", 90), S(S_SEA * 1.3)), tint=(0xD2, 0xB4, 0xFF))
    im = render(sc, ortho(0, 35, (0, 3, 0), 13, (760, 330)), (760, 330), bg=(52, 92, 132), two_sided_light=False)
    cells.append(("Side on: normal, and doubled (30% bigger, tinted lilac)", im))
    cells.append(("", None))
    w = arr(vanilla_img("wither/wither")); v = void_colour(w)
    cells.pop()
    for label, tex, bg, mult in (("Vanilla wither, for comparison", w, (20, 16, 24), None), ("Keeper of the Void, in the End's light", v, (20, 16, 24), None),
                                 ("Keeper of the Void against the End sky (black)", v, (4, 3, 8), np.array([0.8, 0.8, 0.8]))):
        sc = Scene(); add_model(sc, wither(), tex, mul(T(0, 0.9, 0), S(2.0))); steve_at(sc, T(2.6, 0, 0))
        for x in range(-3, 5):
            add_block_model(sc, "minecraft:block/end_stone", (x - 0.5, -1, -0.5))
        im = render(sc, ortho(20, 8, (0.8, 1.9, 0), 62, (380, 330)), (380, 330), bg=KEY, two_sided_light=False)
        cells.append((label, on_backdrop(im, bg, mult)))
    grid_sheet(cells, 3, (766, 330), "The Keepers", os.path.join(out, "06-keepers.png"), label_h=22)


def keeper_design_sheet(out):
    """A proposal, not the mod: the Sea Keeper rebuilt from more parts with eyes and hit parts; the Void Keeper with a glow and a crown."""
    cells = []
    sea = arr(Image.open(os.path.join(ROOT, "src/main/resources/assets/dominion/textures/entity/keeper_of_the_sea.png")).convert("RGBA"))
    WATER = (52, 92, 132)
    BACK, BELLY, EYE, SCAR = (58, 72, 90), (196, 204, 200), (150, 255, 240), (150, 160, 165)
    rng = np.random.RandomState(5)

    def whale(sc, hits=False):
        def seg(hw, y0, y1, z0, z1):
            split = y0 + (y1 - y0) * 0.42
            sc.box((-hw, split, z0), (hw, y1, z1), lambda k: tuple(np.array(BACK) * (0.93 + 0.12 * rng.rand())))
            sc.box((-hw, y0, z0), (hw, split, z1), lambda k: tuple(np.array(BELLY) * (0.95 + 0.08 * rng.rand())))
        seg(2.0, 1.0, 4.0, -10.8, -10); seg(2.6, 0.6, 4.6, -10, -5); seg(3.2, 0.2, 5.6, -5, 1); seg(2.6, 0.6, 5.0, 1, 5)
        seg(1.7, 1.4, 4.2, 5, 8); seg(1.0, 2.0, 3.6, 8, 10)
        sc.box((-4.5, 2.6, 9.5), (4.5, 3.0, 12), BACK); sc.box((-0.25, 5.0, 1), (0.25, 6.4, 3), BACK)
        for sx in (-1, 1):
            sc.box((min(sx * 3.2, sx * 7.5), 1.0, -4), (max(sx * 3.2, sx * 7.5), 1.4, -1), BACK)
            sc.box((min(sx * 7.5, sx * 10.5), 1.0, -3.2), (max(sx * 7.5, sx * 10.5), 1.4, -1), BACK)
            sc.box((min(sx * 2.6, sx * 2.66), 2.3, -8.5), (max(sx * 2.6, sx * 2.66), 2.9, -7.9), EYE)
            for k in range(4):   # throat grooves
                sc.box((sx * (0.4 + k * 0.55) - 0.08, 0.55, -9.6), (sx * (0.4 + k * 0.55) + 0.08, 0.62, -5.2), (120, 128, 128))
        for bx, bz in ((-1.5, -3), (1.0, -1.2), (-0.6, 2.2), (1.6, -7), (-1.9, -8.2)):   # barnacle scars
            sc.box((bx, 5.6 if -5 <= bz < 1 else 5.0 if bz >= 1 else 4.6, bz), (bx + 0.5, (5.6 if -5 <= bz < 1 else 5.0 if bz >= 1 else 4.6) + 0.12, bz + 0.5), SCAR)
        if hits:
            for lo, hi in (((-2.8, 0.4, -10.8), (2.8, 4.8, -5)), ((-3.4, 0, -5), (3.4, 5.8, 5)), ((-1.9, 1.2, 5), (1.9, 4.4, 10))):
                sc.box(lo, hi, (255, 70, 70), alpha=0.28)
            sc.quads.sort(key=lambda q: q[2] < 1)
    view = lambda: ortho(62, 12, (1.0, 2.6, -1.0), 27, (760, 330))
    sc = Scene(); add_model(sc, sea_keeper(), sea, S(4.6)); steve_at(sc, T(5, 0, 9.5))
    sc.box((-2.5, 0.5, -2.5), (2.5, 5.5, 2.5), (255, 70, 70), alpha=0.28); sc.quads.sort(key=lambda q: q[2] < 1)
    cells.append(("Sea Keeper today: six big boxes, no eyes, and one 5-block hit box (red) in a 20-block body", render(sc, view(), (760, 330), bg=WATER, two_sided_light=False)))
    view = lambda: ortho(242, 12, (-1.0, 2.6, 1.0), 27, (760, 330))
    sc = Scene(); whale(sc); steve_at(sc, mul(T(-5, 0, -11.5), R("y", 180)))
    cells.append(("Proposed: a tapered body, dark back over a pale belly, glowing eyes, throat grooves, scars", render(sc, view(), (760, 330), bg=WATER, two_sided_light=False)))
    sc = Scene(); whale(sc, hits=True); steve_at(sc, mul(T(-5, 0, -11.5), R("y", 180)))
    cells.append(("Proposed hit parts (red): head, body and tail, so a hit lands where the body is", render(sc, view(), (760, 330), bg=WATER, two_sided_light=False)))

    w = arr(vanilla_img("wither/wither")); v = void_colour(w)
    hot = (w[..., :3].max(axis=2) > 150) & (w[..., 3] > 0)
    glowtex = v.copy(); glowtex[..., :3] = 0; glowtex[hot, :3] = (214, 170, 255)
    flat = lambda rgb: np.tile(np.array([*rgb, 255], float), (64, 64, 1))
    crown = [P("shard%d" % i, (0 + 8.5 * math.cos(i * math.pi / 4), -8.5 - (i % 2) * 1.5, 8.5 * math.sin(i * math.pi / 4)), [((0, 0), (-0.8, -2, -0.8), (1.6, 4, 1.6), 0, False)]) for i in range(8)]
    heart = [P("heart", (0, 12, 0.5), [((0, 0), (-1.5, -1.5, -1.5), (3, 3, 3), 0, False)])]
    vview = lambda: ortho(20, 8, (0.8, 2.5, 0), 50, (760, 330))

    def void(proposed, glow_pass=False):
        sc = Scene(); m = mul(T(0, 0.9, 0), S(2.0))
        add_model(sc, wither(), glowtex if glow_pass else v, m)
        if proposed:
            add_model(sc, crown, flat((214, 170, 255) if glow_pass else (40, 24, 70)), m)
            add_model(sc, heart, flat((214, 170, 255) if glow_pass else (120, 90, 190)), m)
        steve_at(sc, T(2.6, 0, 0)) if not glow_pass else add_model(sc, humanoid(4, 4, split=True, arms_out=False, hat=True), flat((0, 0, 0)), T(2.6, 0, 0))
        for x in range(-4, 6):
            if glow_pass: sc.box((x - 0.5, -1, -0.5), (x + 0.5, 0, 0.5), (0, 0, 0))
            else: add_block_model(sc, "minecraft:block/end_stone", (x - 0.5, -1, -0.5))
        return render(sc, vview(), (760, 330), bg=(0, 0, 0) if glow_pass else KEY, two_sided_light=False)
    dark = np.array([0.8, 0.8, 0.8])
    cells.append(("Void Keeper today, against the End sky: a dim wither that all but vanishes", on_backdrop(void(False), (4, 3, 8), dark)))
    cells.append(("Proposed: eyes, mouths and a heart that glow, under a crown of floating shards (its own feature)", on_backdrop(void(True), (4, 3, 8), dark, void(True, True))))
    cells.append(("", None))
    grid_sheet(cells, 3, (766, 330), "The Keepers: a design", os.path.join(out, "batch7-keeper-design.png"), label_h=22,
               sub="A proposal drawn with plain boxes. The real textures would be painted to match once the shapes are agreed.")


def keeper_poses_sheet(out):
    """The fight's poses (KeeperOfTheSeaModel.pose), each at full strength, with a player for scale."""
    sea = arr(Image.open(os.path.join(ROOT, "src/main/resources/assets/dominion/textures/entity/keeper_of_the_sea.png")).convert("RGBA"))
    POSES = [("Swimming (for comparison)", None, 0),
             ("Flukes raised, before the slam", [0.12, 0, 0, 0, 0.5, 0.7, 0.2, 0], 0),
             ("The song: head up, jaw dropped", [-0.1, 0, -0.12, 0.75, 0, 0, 0, 0], 0),
             ("The swallow: jaw as wide as it goes", [0, 0, -0.08, 1.0, 0, 0, 0.15, 0], 0),
             ("The breach: stood on its tail, fins flung wide", [0, 0, -0.1, 0.35, -0.3, -0.25, -0.35, 0], 60),
             ("The wallow: rolled on its side, fins thrashing", [0, 1.35, 0.08, 0.2, -0.15, -0.2, 0, 0.7], 0),
             ("The dive: nose down, flukes thrown high", [0.6, 0, 0.1, 0, 0.35, 0.5, 0.8, 0], 0)]
    cells = []
    for label, pose, pitch in POSES:
        sc = Scene()
        m = mul(T(0, 4, 0), T(0, 2.0, 0), R("x", -pitch), T(0, -2.0, 0), S(4.6))   # the renderer pitches it about its middle
        add_model(sc, sea_keeper(pose=pose), sea, m)
        steve_at(sc, T(6, 0, 8))
        cells.append((label, render(sc, ortho(62, 12, (1.0, 6.5, -1.0), 15, (500, 380)), (500, 380), bg=(52, 92, 132), two_sided_light=False)))
    grid_sheet(cells, 4, (506, 380), "Keeper of the Sea: the fight's poses", os.path.join(out, "keeper-fight-poses.png"), label_h=22)


def border_sheet(out):
    """BorderRenderer's wall and ground line over stepped terrain, with two neighbours and wilderness."""
    def scene(states=False):
        sc = Scene()
        rng = np.random.RandomState(3)
        H = lambda x, z: int(1.2 + 1.3 * math.sin(x * 0.45) + 0.8 * math.cos(z * 0.6))
        for x in range(-9, 10):
            for z in range(-7, 8):
                h = H(x, z)
                add_block_model(sc, "minecraft:block/dirt", (x, h - 1, z))
                sc.box((x, h - 1, z), (x + 1, h + 0.004, z + 1), lambda k: tuple(np.array((145, 189, 89)) * (0.62 + 0.06 * rng.rand())), faces="u")
                sc.box((x, h - 1.0, z), (x + 1, h - 0.001, z + 1), (120, 92, 62), faces="nsew")
        return sc, H
    WALL, LINE, INSET = 2.5, 0.35, 0.03

    def edge(sc, H, axis, line, along, inside, rgb, a_scale=1.0):
        bx, bz = (int(math.floor(line + inside * 0.5)), along) if axis == 0 else (along, int(math.floor(line + inside * 0.5)))
        g = H(bx, bz); y0 = g + 0.02
        wall = line + inside * INSET; inner = line + inside * (INSET + LINE)
        steps = 10
        for i in range(steps):   # the wall fades from alpha 150 at the ground to 0 at the top
            ya, yb = y0 + (WALL - 0.02) * i / steps, y0 + (WALL - 0.02) * (i + 1) / steps
            al = 150 / 255 * (1 - (i + 0.5) / steps) * a_scale
            q = [(wall, ya, along), (wall, ya, along + 1), (wall, yb, along + 1), (wall, yb, along)] if axis == 0 else [(along, ya, wall), (along + 1, ya, wall), (along + 1, yb, wall), (along, yb, wall)]
            sc.quad(q, rgb, alpha=al)
        q = [(wall, y0, along), (wall, y0, along + 1), (inner, y0, along + 1), (inner, y0, along)] if axis == 0 else [(along, y0, wall), (along + 1, y0, wall), (along + 1, y0, inner), (along, y0, inner)]
        sc.quad(q, rgb, alpha=210 / 255)

    def edge2(sc, H, axis, line, along, inside, rgb, style):
        """Proposed styles. yours: ground line and a knee-high wall. ally: the full wall, dashed. stranger: the full
        wall, solid (today's look). siege: the solid wall, taller, with red bars running through it."""
        bx, bz = (int(math.floor(line + inside * 0.5)), along) if axis == 0 else (along, int(math.floor(line + inside * 0.5)))
        g = H(bx, bz); y0 = g + 0.02
        wall = line + inside * INSET; inner = line + inside * (INSET + LINE)
        top = {"yours": 0.9, "ally": WALL, "stranger": WALL, "siege": WALL + 1.0}[style]
        for k in range(4):   # quarter-block segments along the edge
            a0, a1 = along + k / 4, along + (k + 1) / 4
            if style == "ally" and k % 2: continue
            col = (230, 40, 40) if style == "siege" and k % 2 else rgb
            for i in range(10):
                ya, yb = y0 + (top - 0.02) * i / 10, y0 + (top - 0.02) * (i + 1) / 10
                al = 150 / 255 * (1 - (i + 0.5) / 10) * (1.5 if style == "siege" else 1.0)
                q = [(wall, ya, a0), (wall, ya, a1), (wall, yb, a1), (wall, yb, a0)] if axis == 0 else [(a0, ya, wall), (a1, ya, wall), (a1, yb, wall), (a0, yb, wall)]
                sc.quad(q, col, alpha=min(1.0, al))
            q = [(wall, y0, a0), (wall, y0, a1), (inner, y0, a1), (inner, y0, a0)] if axis == 0 else [(a0, y0, wall), (a1, y0, wall), (a1, y0, inner), (a0, y0, inner)]
            sc.quad(q, col, alpha=230 / 255)

    def design(out):
        cells = []
        g, y = (0x3C, 0xB4, 0x4B), (0xFF, 0xE1, 0x19)
        for label, left, right in (("Today: every border is the same wall, whoever it belongs to", None, None),
                                   ("Proposed. Your own land (left): a low wall. A stranger's (right): the full wall, as today", "yours", "stranger"),
                                   ("Proposed. An ally's land (right, you hold a treaty): the same wall, dashed", "yours", "ally"),
                                   ("Proposed. A cell under siege (right): taller, with red bars through it", "yours", "siege")):
            sc, H = scene()
            steve_at(sc, T(-2.5, H(-3, 3), 3.5))
            for z in range(-7, 2):
                if left is None: edge(sc, H, 0, 0, z, -1, g); edge(sc, H, 0, 0, z, 1, y)
                else: edge2(sc, H, 0, 0, z, -1, g, left); edge2(sc, H, 0, 0, z, 1, y, right)
            for x in range(-9, 9):
                c, st = (g, left) if x < 0 else (y, right)
                if left is None: edge(sc, H, 1, 2, x, -1, c)
                else: edge2(sc, H, 1, 2, x, -1, c, st)
            sc.quads.sort(key=lambda q: q[2] < 1)
            cells.append((label, render(sc, ortho(200, 22, (0, 2.2, 0), 46, (760, 380)), (760, 380), bg=DAY_BG, two_sided_light=False)))
        grid_sheet(cells, 2, (766, 380), "Claim borders: a design for showing whose land it is to you", os.path.join(out, "batch6-border-design.png"), label_h=22,
                   sub="Colour still says who owns it. The shape of the wall says what it means for you: yours, an ally's, a stranger's, or under siege.")
    if out.endswith("#design"):
        return design(out[:-7])
    cells = []
    for label, pairs in (("Your land (green, left) meets a neighbour's (yellow); wilderness in front", ((0x3CB44B, 0xFFE119),)),
                         ("Two look-alike colours side by side: red and maroon", ((0xE6194B, 0x800000),)),
                         ("Two pale colours side by side: lavender and white", ((0xDCBEFF, 0xFFFFFF),))):
        a, b = pairs[0]; ca = ((a >> 16) & 255, (a >> 8) & 255, a & 255); cb = ((b >> 16) & 255, (b >> 8) & 255, b & 255)
        sc, H = scene()
        steve_at(sc, T(-2.5, H(-3, 3), 3.5))
        for z in range(-7, 2):
            edge(sc, H, 0, 0, z, -1, ca); edge(sc, H, 0, 0, z, 1, cb)
        for x in range(-9, 0):
            edge(sc, H, 1, 2, x, -1, ca)
        for x in range(0, 9):
            edge(sc, H, 1, 2, x, -1, cb)
        # transparent quads must come last: the renderer blends in submission order
        sc.quads.sort(key=lambda q: q[2] < 1)
        cells.append((label, render(sc, ortho(200, 22, (0, 2.2, 0), 46, (760, 380)), (760, 380), bg=DAY_BG, two_sided_light=False)))
    grid_sheet(cells, 1, (766, 380), "Claim borders in the world (wall style)", os.path.join(out, "11-border.png"), label_h=22,
               sub="The border shows one thing only: the owner's colour. Yours, an ally's, a besieged cell and a stranger's all draw the same way.")


EXTRA = {"keeper-poses-design": keeper_poses_sheet, "sea-design": lambda out: keepers_sheet(out + "#sea"), "keeper-design": keeper_design_sheet, "border-design": lambda out: border_sheet(out + "#design"), "tokens": token_sheets, "biome": biome_sheet, "scale": scale_sheet, "items": items_sheet, "blocks": blocks_sheet, "keepers": keepers_sheet, "border": border_sheet}
if __name__ == "__main__":
    for k in sys.argv[2:] or [k for k in EXTRA if not k.endswith("-design")]:
        if k in EXTRA: EXTRA[k](sys.argv[1])
