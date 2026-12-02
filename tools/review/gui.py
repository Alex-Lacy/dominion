"""Dominion's screens, laid out by the same arithmetic as the screen classes and drawn with vanilla's font and
button sprites, so text overflow and layout can be reviewed at several GUI sizes without a client.

Each function mirrors one class in client/: when a screen's layout code changes, change it here too.
Run: MC_JAR_DIR=<unpacked client jar> python3 tools/review/gui.py <out dir>
"""
import json, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import VANILLA, ROOT

TEX = os.path.join(VANILLA, "assets/minecraft/textures")
CODES = {"0": 0x000000, "1": 0x0000AA, "2": 0x00AA00, "3": 0x00AAAA, "4": 0xAA0000, "5": 0xAA00AA, "6": 0xFFAA00, "7": 0xAAAAAA,
         "8": 0x555555, "9": 0x5555FF, "a": 0x55FF55, "b": 0x55FFFF, "c": 0xFF5555, "d": 0xFF55FF, "e": 0xFFFF55, "f": 0xFFFFFF}
GREEN, YELLOW, RED, GRAY, BLUE, AQUA, DARK_GREEN, DARK_GRAY, WHITE = 0x55FF55, 0xFFFF55, 0xFF5555, 0xAAAAAA, 0x5555FF, 0x55FFFF, 0x00AA00, 0x555555, 0xFFFFFF


class Font:
    """Vanilla's bitmap font: glyphs from the default font's bitmap providers; anything else falls back (as the game falls back to unifont)."""

    def __init__(self):
        self.glyph = {}
        d = json.load(open(os.path.join(VANILLA, "assets/minecraft/font/include/default.json")))
        for p in reversed(d["providers"]):
            if p.get("type") != "bitmap":
                continue
            img = np.asarray(Image.open(os.path.join(TEX, p["file"].split(":")[1])).convert("RGBA"))
            rows = p["chars"]; ch = img.shape[0] // len(rows); cw = img.shape[1] // len(rows[0])
            height = p.get("height", 8); asc = p.get("ascent", 7)
            for r, row in enumerate(rows):
                for c, char in enumerate(row):
                    if char in ("\u0000", " "):
                        continue
                    cell = img[r * ch:(r + 1) * ch, c * cw:(c + 1) * cw, 3] > 0
                    cols = np.where(cell.any(axis=0))[0]
                    if not len(cols):
                        continue
                    k = height / ch
                    self.glyph[char] = (cell[:, :cols[-1] + 1], int(0.5 + (cols[-1] + 1) * k) + 1, 7 - asc, k)
        self.fallback = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 9)
        self.missing = set()

    def cw(self, ch):
        if ch == " ":
            return 4
        g = self.glyph.get(ch)
        if g is None:
            self.missing.add(ch)
            return 9   # a unifont glyph is 8 wide plus a pixel
        return g[1]

    def width(self, s):
        w, skip = 0, False
        for ch in s:
            if skip: skip = False; continue
            if ch == "§": skip = True; continue
            w += self.cw(ch)
        return w

    def draw(self, img, s, x, y, rgb=WHITE, shadow=True):
        px = img.load(); W, H = img.size
        col = rgb; skip = False
        for ch in s:
            if skip:
                col = CODES.get(ch, col); skip = False; continue
            if ch == "§":
                skip = True; continue
            if ch != " ":
                g = self.glyph.get(ch)
                c = ((col >> 16) & 255, (col >> 8) & 255, col & 255)
                sh = tuple(v // 4 for v in c)
                if g is None:
                    d = ImageDraw.Draw(img)
                    if shadow: d.text((x + 1, y - 1), ch, fill=sh, font=self.fallback)
                    d.text((x, y - 2), ch, fill=c, font=self.fallback)
                else:
                    cell, _, dy, k = g
                    for passes in ((1, sh), (0, c)) if shadow else ((0, c),):
                        o, cc = passes
                        for gy in range(cell.shape[0]):
                            for gx in range(cell.shape[1]):
                                if cell[gy, gx]:
                                    X, Y = x + int(gx * k) + o, y + dy + int(gy * k) + o
                                    if 0 <= X < W and 0 <= Y < H:
                                        px[X, Y] = cc
            x += self.cw(ch)
        return x


FONT = None


def font():
    global FONT
    if FONT is None:
        FONT = Font()
    return FONT


class Gui:
    def __init__(self, w, h, backdrop=True):
        self.w, self.h = w, h
        rng = np.random.RandomState(7)
        if backdrop:   # a blurred world behind a dark veil, as the game draws behind a screen
            a = np.zeros((h, w, 3), float)
            a[:h // 2] = (96, 132, 176); a[h // 2:] = (70, 104, 52)
            a += rng.randint(-10, 10, (h, w, 1))
            a = a * 0.45
        else:
            a = np.zeros((h, w, 3), float) + 16
        self.img = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))
        self.over = []   # (x, y, w, h, what) of text that ran past its box

    def fill(self, x0, y0, x1, y1, argb):
        a = ((argb >> 24) & 255) / 255; c = np.array([(argb >> 16) & 255, (argb >> 8) & 255, argb & 255], float)
        x0, y0, x1, y1 = max(0, x0), max(0, y0), min(self.w, x1), min(self.h, y1)
        if x1 <= x0 or y1 <= y0:
            return
        arr = np.asarray(self.img).astype(float)
        arr[y0:y1, x0:x1] = arr[y0:y1, x0:x1] * (1 - a) + c * a
        self.img = Image.fromarray(arr.astype(np.uint8))

    def outline(self, x, y, w, h, argb):
        self.fill(x, y, x + w, y + 1, argb); self.fill(x, y + h - 1, x + w, y + h, argb)
        self.fill(x, y + 1, x + 1, y + h - 1, argb); self.fill(x + w - 1, y + 1, x + w, y + h - 1, argb)

    def text(self, s, x, y, rgb=WHITE, shadow=True):
        font().draw(self.img, s, x, y, rgb, shadow)

    def sprite9(self, name, x, y, w, h, border=3):
        sp = Image.open(os.path.join(TEX, "gui/sprites/widget", name + ".png")).convert("RGBA")
        sw, sh = sp.size; b = min(border, w // 2, h // 2)
        out = Image.new("RGBA", (w, h))
        xs = [(0, b, 0, b), (b, sw - b, b, w - b), (sw - b, sw, w - b, w)]
        ys = [(0, b, 0, b), (b, sh - b, b, h - b), (sh - b, sh, h - b, h)]
        for sx0, sx1, dx0, dx1 in xs:
            for sy0, sy1, dy0, dy1 in ys:
                if dx1 > dx0 and dy1 > dy0:
                    out.paste(sp.crop((sx0, sy0, sx1, sy1)).resize((dx1 - dx0, dy1 - dy0), Image.NEAREST), (dx0, dy0))
        self.img.paste(out, (x, y), out)

    def button(self, label, x, y, w, h, active=True, rgb=WHITE):
        self.sprite9("button" if active else "button_disabled", x, y, w, h)
        if label:
            tw = font().width(label)
            if tw > w - 4:
                self.over.append((x, y, w, h, "button '%s' is %d wide in a %d box" % (label, tw, w)))
            self.text(label, x + (w - tw) // 2, y + (h - 8) // 2, rgb if active else 0xA0A0A0)

    def string_widget(self, s, x, y, w, rgb=WHITE):
        """StringWidget: centred in its box; text wider than the box scrolls in game, so it is flagged here."""
        tw = font().width(s)
        if tw > w:
            self.over.append((x, y, w, 10, "'%s' is %d wide in a %d box (the game scrolls it)" % (s[:28], tw, w)))
            self.text(s, x, y, rgb)
        else:
            self.text(s, x + (w - tw) // 2, y, rgb)

    def scaled(self, k):
        return self.img.resize((self.w * k, self.h * k), Image.NEAREST)


def wrap(text, w):
    f = font(); out = []; line = ""
    for word in text.split(" "):
        nxt = word if not line else line + " " + word
        if line and f.width(nxt) > w:
            out.append(line)
            last = ""
            for i in range(len(line) - 2, -1, -1):
                if line[i] == "§": last = "§" + line[i + 1]; break
            line = last + word
        else:
            line = nxt
    if line: out.append(line)
    return out


# ----- the claim table (client/ClaimTableScreen) -----

MINE, OPEN, WILD, OTHER, STRONGHOLD, SEA = range(6)
SYMBOL = ["■", "+", "·", "■", "◆", "~"]
KIND_RGB = [0x55FF55, 0xFFFF55, 0xAAAAAA, 0xFF5555, 0xFF55FF, 0x5555FF]
CODE = ["§a", "§e", "§7", "§c", "§d", "§9"]
KIND = ["Yours", "You can claim this now", "Wilderness", "Someone else's", "Stronghold commons", "Sea"]


def sample_map(radius=7, picker=False):
    """A plausible corner of a world: your land, two neighbours, a coast, and the cells you could buy next."""
    side = 2 * radius + 1; cells = []
    biomes = {"plains": 0x8dbb55, "forest": 0x4c8a35, "dark forest": 0x2f5a26, "birch forest": 0x86b35f, "desert": 0xdfcf86,
              "snowy plains": 0xeef3f6, "stony peaks": 0x8e9095, "ocean": 0x2e5d9e, "beach": 0xe3d7a1, "savanna": 0xb4ad55}
    for dz in range(side):
        for dx in range(side):
            x, z = dx - radius, dz - radius
            b = "plains"
            if x + z > 6: b = "ocean"
            elif x + z > 5: b = "beach"
            elif x < -3 and z < 0: b = "snowy plains"
            elif x < -2: b = "stony peaks"
            elif z > 2: b = "desert"
            elif z < -3: b = "dark forest"
            elif x > 2: b = "birch forest"
            elif (x + z) % 3 == 0: b = "forest"
            kind, owner, rgb = WILD, "", 0
            if b == "ocean": kind = SEA
            if abs(x) <= 1 and abs(z) <= 1 or (x == 2 and z == 0): kind = MINE
            elif -6 <= x <= -4 and -5 <= z <= -3: kind, owner, rgb = OTHER, "Brindlewood", 0xFFE119
            elif 3 <= x <= 5 and -6 <= z <= -4: kind, owner, rgb = OTHER, "Ann", 0xDCBEFF
            elif kind == WILD and (abs(x) <= 2 and abs(z) <= 2 or (x == 3 and z == 0)) and max(abs(x), abs(z)) == 2 or (kind == WILD and x == 3 and abs(z) <= 1):
                kind = OPEN
            cells.append({"kind": kind, "biome": b, "owner": owner, "rgb": rgb, "biomeRgb": biomes[b], "vein": picker and (dx * 7 + dz * 3) % 11 == 0})
    return {"radius": radius, "side": side, "cells": cells, "picker": picker, "canPay": True}


OPEN_DETAIL = ("§7Your claim #8 (each claim costs a little more).\n§7Priced (narrow spur 25% more)."
               "\n§7birch forest (100%): birch, oak; bees; grows wheat, pumpkins.\n§7Ore: none known. Dowse it to be sure.")
PRICE, NEED = "12 Birch Log, 6 Honeycomb, 4 Iron Ingot, 3 Pumpkin", "4 Honeycomb, 3 Pumpkin"


def light(rgb):
    return 0.299 * (rgb >> 16 & 255) + 0.587 * (rgb >> 8 & 255) + 0.114 * (rgb & 255) > 150


def clip(lines, n, w):
    if len(lines) <= n: return lines
    out = lines[:n]; last = out[-1]
    while len(last) > 4 and font().width(last + "...") > w: last = last[:-1]
    out[-1] = last + "..."
    return out


def brighten(para):
    import re
    m = re.match(r"^(?:§7)?([a-z][a-z ]* \(\d+%\):)(.*)$", para)
    return "§f" + m.group(1) + "§7" + m.group(2) if m else para


def claim_table(width, height, radius=7, picker=False, sel=(3, 0), detail=OPEN_DETAIL, note="", need=NEED):
    g = Gui(width, height); f = font(); m = sample_map(radius, picker)
    side = m["side"]
    size = max(5, min(16, (height - 40) // side))
    gridW = side * size
    panelW = min(170, max(110, width - gridW - 30))
    left = max(6, (width - gridW - 10 - panelW) // 2)
    top = max(20, (height - gridW) // 2)
    title = "Pick where to start: north is up. WASD or arrows move the map." if picker else "Claims map: north is up. WASD or arrows move the map."
    if f.width(title) > gridW:
        title = "Pick where to start (north is up)" if picker else "Claims map (north is up)"
    px = left + gridW + 10
    cell = m["cells"][(sel[1] + radius) * side + sel[0] + radius]
    owners = {}
    for c in m["cells"]:
        if c["kind"] == OTHER and c["owner"]: owners.setdefault(c["owner"], c["rgb"])
    key = [("□ yours", GREEN), ("+ can found" if picker else "+ open", YELLOW), ("A others", RED), ("@ you", WHITE)] + ([("◆ ore", AQUA)] if picker else []) + [("colour: biome", GRAY)]
    legend = []
    for item in key:
        if legend and sum(f.width(t) for t, _ in legend[-1]) + f.width("  ") + f.width(item[0]) <= panelW:
            legend[-1].append(("  ", WHITE)); legend[-1].append(item)
        else:
            legend.append([item])
    buttons = 24 + 24 + 24 + len(legend) * 10 + (10 if owners else 0) + 4 + 20
    bottom = max(top + gridW, min(height - 6, top + gridW + 20))
    is_open = not picker and cell["kind"] == OPEN
    lacking = is_open and bool(need)
    pinned = []
    if is_open:
        room = max(2, min(5, (height - 6 - (top + 50) - buttons - 8) // 10))
        nl = clip(wrap("§cStill needed:§f " + need + "." if lacking else "§aYou have everything.", panelW), max(1, room // 2), panelW)
        pinned = clip(wrap("§7Price:§6 " + PRICE + ".", panelW), max(1, room - len(nl)), panelW) + nl
    buttons += len(pinned) * 10 + 8 if pinned else 0
    btnTop = max(top + 50, bottom - buttons)
    textBottom = btnTop - 6
    # background panel, then widgets
    g.fill(px - 4, top - 4, px + panelW + 4, textBottom + 2, 0xC8101014)
    if pinned:
        g.fill(px - 4, btnTop - 4, px + panelW + 4, btnTop + len(pinned) * 10 + 2, 0xE0101014)
        g.fill(px - 4, btnTop - 4, px + panelW + 4, btnTop - 3, 0xFFD4A017)
    g.string_widget(title, left, top - 14, gridW)
    for dz in range(side):
        for dx in range(side):
            g.sprite9("button", left + dx * size, top + dz * size, size, size)
    paras = [["§fCell %d, %d" % (40 + sel[0], -12 + sel[1])]]
    kind_name = KIND[cell["kind"]]
    if picker and cell["kind"] == OPEN: kind_name = "Far enough from others to found"
    if picker and cell["kind"] == WILD: kind_name = "Too close to others to found"
    head = wrap(CODE[cell["kind"]] + (cell["owner"] + "'s land" if cell["kind"] == OTHER and cell["owner"] else kind_name), panelW)
    head += wrap("§7Biome: §f" + cell["biome"], panelW)
    paras.append(head)
    for para in detail.split("\n") if detail else []:
        paras.append(wrap(brighten(para), panelW))
    if note: paras.append(wrap(note, panelW))
    lines = []
    for p in paras:
        if lines: lines.append(None)
        lines += p
    y = top; shown = 0
    for i, line in enumerate(lines):
        h = 4 if line is None else 10
        if y + h + 10 > textBottom and i < len(lines) - 1:
            g.string_widget("▼ scroll for more", px, y, panelW, DARK_GRAY)
            break
        if line is not None:
            g.string_widget(line, px, y, panelW)
        y += h; shown = i + 1
    hidden = len(lines) - shown
    y = btnTop
    for line in pinned:
        g.string_widget(line, px, y, panelW); y += 10
    if pinned: y += 8
    bw = (panelW - 12) // 7
    for i, a in enumerate(["←", "↑", "↓", "→", "@", "-"]):
        g.button(a, px + i * (bw + 2), y, bw, 20)
    g.button("+", px + 6 * (bw + 2), y, panelW - 6 * (bw + 2), 20)
    y += 24
    if picker:
        g.button("Start here", px, y, panelW, 20, cell["kind"] not in (SEA, OTHER))
    else:
        g.button("Pay for this cell", px, y, panelW, 20, is_open and not lacking)
    y += 24
    g.button("Deed tray", px, y, panelW, 20); y += 24
    for leg in legend:
        tw = sum(f.width(s) for s, _ in leg)
        if tw > panelW: g.over.append((px, y, panelW, 10, "legend line is %d wide in a %d panel" % (tw, panelW)))
        x = px + max(0, (panelW - tw) // 2)
        for s, c in leg:
            g.text(s, x, y, c); x += f.width(s)
        y += 10
    if owners:
        tw = sum(f.width(n + "  ") for n in owners)
        x = px + max(0, (panelW - tw) // 2)
        for n, rgb in owners.items():
            g.text(n + "  ", x, y, rgb); x += f.width(n + "  ")
        y += 10
    y += 4
    g.button("Close", px, y, panelW, 20)
    if y + 20 > height: g.over.append((px, y, panelW, 20, "Close button ends at %d on a %d tall screen" % (y + 20, height)))
    # the cells over their buttons (extractRenderState)
    for dz in range(side):
        for dx in range(side):
            c = m["cells"][dz * side + dx]
            x, yy = left + dx * size, top + dz * size
            owned = c["kind"] == OTHER and c["owner"]; mine = c["kind"] == MINE
            here = dx == radius and dz == radius
            big = size >= 9; w = size - 1 if big else size
            lt = light(c["biomeRgb"])
            g.fill(x, yy, x + size, yy + size, 0xFF16161A)
            g.fill(x, yy, x + w, yy + w, 0xFF000000 | c["biomeRgb"])
            if owned or mine or c["kind"] == 4:
                fr = 0xFF000000 | (c["rgb"] if owned else 0x55FF55 if mine else 0xFF55FF)
                g.outline(x, yy, w, w, fr)
                if big: g.outline(x + 1, yy + 1, w - 2, w - 2, fr)
            elif c["kind"] == OPEN:
                mark = 0xFF7A4E00 if lt else 0xFFFFE040; ln = max(2, w // 3)
                for k in range(4):
                    ex = x if k & 1 == 0 else x + w - ln; ey = yy if k & 2 == 0 else yy + w - 1
                    g.fill(ex, ey, ex + ln, ey + 1, mark)
                    ex = x if k & 1 == 0 else x + w - 1; ey = yy if k & 2 == 0 else yy + w - ln
                    g.fill(ex, ey, ex + 1, ey + ln, mark)
            if c["vein"]:
                gem = 0xFF006A7A if lt else 0xFF55FFFF; gx = x + w - (5 if big else 2); gy = yy + (2 if big else 0)
                if big:
                    g.fill(gx + 1, gy, gx + 2, gy + 3, gem); g.fill(gx, gy + 1, gx + 3, gy + 2, gem)
                else:
                    g.fill(gx, gy, gx + 2, gy + 2, gem)
            if big:
                sym = "@" if here else c["owner"][0].upper() if owned else "+" if c["kind"] == OPEN else "◆" if c["kind"] == 4 else ""
                if sym: g.text(sym, x + (w - f.width(sym)) // 2 + 1, yy + (w - 8) // 2 + 1, 0x202020 if lt else WHITE, shadow=not lt)
            elif here:
                g.fill(x + size // 2 - 1, yy + size // 2 - 1, x + size // 2 + 1, yy + size // 2 + 1, 0xFF202020 if lt else 0xFFFFFFFF)
            if (dx - radius, dz - radius) == sel:
                g.outline(x - 1, yy - 1, size + 2, size + 2, 0xFFFFFFFF)
    return g, {"cell": size, "panel": panelW, "hidden_lines": hidden, "over": g.over}


# ----- container screens (TradingPostScreen, TreatyTableScreen) -----

def slots(g, x, y, pts):
    for sx, sy in pts:
        g.fill(x + sx - 1, y + sy - 1, x + sx + 17, y + sy + 17, 0xFF373737)
        g.fill(x + sx, y + sy, x + sx + 17, y + sy + 17, 0xFFFFFFFF)
        g.fill(x + sx, y + sy, x + sx + 16, y + sy + 16, 0xFF8B8B8B)


def panel(g, x, y, w, h):
    """Twin of client/Frames.panel."""
    g.fill(x, y, x + w, y + h, 0xFF000000); g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFC6C6C6)
    g.fill(x + 1, y + 1, x + w - 3, y + 3, 0xFFFFFFFF); g.fill(x + 1, y + 1, x + 3, y + h - 3, 0xFFFFFFFF)
    g.fill(x + 3, y + h - 3, x + w - 1, y + h - 1, 0xFF555555); g.fill(x + w - 3, y + 3, x + w - 1, y + h - 1, 0xFF555555)


def inv_slots(inv_y):
    pts = [(8 + c * 18, inv_y + r * 18) for r in range(3) for c in range(9)]
    return pts + [(8 + c * 18, inv_y + 58) for c in range(9)]


def trim(s, w):
    f = font()
    if f.width(s) <= w: return s
    while s and f.width(s + "...") > w: s = s[:-1]
    return s + "..."


def trading_post(width=427, height=240, as_owner=True, owner="Brindlewood", visitor="Ann", owner_ok=True, visitor_ok=False):
    g = Gui(width, height); OWNER_Y, VISITOR_Y, INV_Y = 29, 81, 151
    iw, ih = 176, INV_Y + 82
    x, y = (width - iw) // 2, (height - ih) // 2
    panel(g, x, y, iw, ih)
    myY = OWNER_Y if as_owner else VISITOR_Y
    g.fill(x + 5, y + myY - 3, x + 171, y + myY + 39, 0xFFE0B040); g.fill(x + 6, y + myY - 2, x + 170, y + myY + 38, 0xFFC6C6C6)
    pts = [(8 + (i % 9) * 18, OWNER_Y + (i // 9) * 18) for i in range(18)] + [(8 + (i % 9) * 18, VISITOR_Y + (i // 9) * 18) for i in range(18)]
    slots(g, x, y, pts + inv_slots(INV_Y))
    dark = 0x404040
    g.text("Trading Post", x + 8, y + 6, dark, False)
    g.text(trim(owner + "'s side" + (" (yours)" if as_owner else ""), 160), x + 8, y + OWNER_Y - 11, dark, False)
    g.text(trim("Visitor" if as_owner else visitor + " (yours)", 160), x + 8, y + VISITOR_Y - 11, dark, False)
    sy = VISITOR_Y + 42
    g.text(trim("Owner: " + ("accepted" if owner_ok else "not yet"), 96), x + 8, y + sy - 4, DARK_GREEN if owner_ok else DARK_GRAY, False)
    g.text(trim("Visitor: " + ("accepted" if visitor_ok else "not yet"), 96), x + 8, y + sy + 6, DARK_GREEN if visitor_ok else DARK_GRAY, False)
    g.text("Inventory", x + 8, y + INV_Y - 11, dark, False)
    mine = owner_ok if as_owner else visitor_ok
    g.button("Accepted" if mine else "Accept", x + 108, y + VISITOR_Y + 38, 60, 16, True, GREEN if mine else WHITE)
    if ih > height: g.over.append((x, y, iw, ih, "the screen is %d tall on a %d tall window" % (ih, height)))
    return g


def treaty_table(width=427, height=240, as_host=True, host="Brindlewood", guest="Ann", tier=("Trust", "doors, buttons and levers (so iron doors), chests and other containers"),
                 host_signed=True, guest_signed=False, terms="20 iron a week for the east gate"):
    g = Gui(width, height); PAPER_Y, INV_Y = 20, 146
    iw, ih = 176, INV_Y + 82
    x, y = (width - iw) // 2, (height - ih) // 2
    panel(g, x, y, iw, ih)
    slots(g, x, y, [(8, PAPER_Y)] + inv_slots(INV_Y))
    dark = 0x404040; lh = 10
    desc = wrap((guest or "a guest") + " may use " + tier[1] + " in " + host + "'s land.", 160)
    label = wrap("Your terms (not enforced):" if as_host else "Terms (the owner writes them):", 160)
    room = max(1, (INV_Y - 11 - 2 - (PAPER_Y + 21) - 2 - len(label) * lh - 17 - 2 * lh) // lh)
    if len(desc) > room:
        desc = desc[:room]; desc[-1] = trim(desc[-1] + " ...", 159)
    yy = PAPER_Y + 21; descY = yy; yy += len(desc) * lh + 2; labelY = yy; yy += len(label) * lh; boxY = yy; yy += 17; statusY = yy
    g.text("Treaty Table", x + 8, y + 6, dark, False)
    g.button("Tier: " + tier[0], x + 30, y + PAPER_Y - 1, 138, 18, as_host)
    for i, l in enumerate(desc): g.text(l, x + 8, y + descY + i * lh, dark, False)
    for i, l in enumerate(label): g.text(l, x + 8, y + labelY + i * lh, dark, False)
    g.fill(x + 7, y + boxY - 1, x + 169, y + boxY + 15, 0xFFFFFFFF); g.fill(x + 8, y + boxY, x + 168, y + boxY + 14, 0xFF000000)
    g.text(trim(terms, 152), x + 12, y + boxY + 3, 0xE0E0E0)
    mine = host_signed if as_host else guest_signed
    g.button("Signed" if mine else "Sign", x + 8, y + statusY, 70, 16, True, GREEN if mine else WHITE)
    g.text(trim("Owner: " + ("signed" if host_signed else "not yet"), 86), x + 84, y + statusY, DARK_GREEN if host_signed else DARK_GRAY, False)
    g.text(trim((guest + ": " + ("signed" if guest_signed else "not yet")) if guest else "Guest: none here", 86), x + 84, y + statusY + lh, DARK_GREEN if guest_signed else DARK_GRAY, False)
    g.text("Inventory", x + 8, y + INV_Y - 11, dark, False)
    if statusY + 2 * lh > INV_Y - 11: g.over.append((x, y, iw, ih, "the signatures end at %d, the inventory label starts at %d" % (statusY + 2 * lh, INV_Y - 11)))
    if ih > height: g.over.append((x, y, iw, ih, "the screen is %d tall on a %d tall window" % (ih, height)))
    return g


def world_screen(width=427, height=240):
    g = Gui(width, height, backdrop=False)
    x, w, y = width // 2 - 155, 310, 28
    g.string_widget("Dominion world settings", x, 12, w)
    by = height - 28; step = max(21, min(24, (by - 16 - y) // 7))
    for label in ("Players: 4", "World size: 100%", "Land vs ocean: 55% of the map is land", "Total ore: 100%", "Vein spread: 100%",
                  "Number of veins: 100%", "Vein shape: in between, 50% upright"):
        g.sprite9("slider", x, y, w, 20)
        g.sprite9("slider_handle", x + int((w - 8) * 0.4), y, 8, 20)
        tw = font().width(label); g.text(label, x + (w - tw) // 2, y + 6)
        y += step
    y = min(y + 6, by - 14)
    g.string_widget("Land about 2400 blocks across, 86 ore veins (2 diamond)", x, y, w)
    if y + 12 > by: g.over.append((x, y, w, 12, "the summary line ends at %d, the Done button starts at %d" % (y + 12, by)))
    g.button("Done", width // 2 - 155, by, 150, 20); g.button("Cancel", width // 2 + 5, by, 150, 20)
    return g


def sheet(out):
    BG = (38, 40, 46); INK = (225, 228, 232); DIM = (150, 155, 165)
    tf = lambda s, b=False: ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf" % ("-Bold" if b else ""), s)
    report = {}

    def compose(name, title, shots, k=2):
        W = sum(s[1].w * k + 16 for s in shots) + 8; H = max(s[1].h * k for s in shots) + 84
        im = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(im); d.text((12, 10), title, fill=INK, font=tf(20, True))
        x = 12
        for label, g in shots:
            im.paste(g.scaled(k), (x, 44)); d.text((x, 48 + g.h * k), label, fill=INK, font=tf(12))
            for i, o in enumerate(g.over[:2]):
                d.text((x, 62 + g.h * k + i * 13), "overflow: " + o[4], fill=(240, 110, 100), font=tf(11))
            report[name + ": " + label] = [o[4] for o in g.over]
            x += g.w * k + 16
        im.save(os.path.join(out, name)); print("wrote", name)
    a, ia = claim_table(480, 270); b, ib = claim_table(640, 360)
    compose("07-claim-table.png", "Claim table map", [("480 x 270 (1080p at GUI scale 4): %d px cells, %d lines hidden" % (ia["cell"], ia["hidden_lines"]), a),
                                                       ("640 x 360 (1080p at GUI scale 3): %d px cells, %d lines hidden" % (ib["cell"], ib["hidden_lines"]), b)], 2)
    c, ic = claim_table(320, 240, radius=13); e, ie = claim_table(427, 240, radius=10, picker=True, sel=(2, 2), detail="§7Far from other players. Good land for a start.\n§7plains (100%): oak; cows, sheep; grows wheat, carrots.")
    compose("08-claim-table-small.png", "Claim table map: smallest window, zoomed out, and the start picker",
            [("320 x 240, zoomed right out: %d px cells, %d lines hidden" % (ic["cell"], ic["hidden_lines"]), c), ("427 x 240, start picker: %d px cells" % ie["cell"], e)], 2)
    compose("09-trade-and-treaty.png", "Trading post and treaty table (427 x 240)",
            [("Trading post, as the owner, owner accepted", trading_post()), ("Trading post, as the visitor", trading_post(as_owner=False, owner_ok=False)),
             ("Treaty table, as the owner", treaty_table()), ("Treaty table, as the guest, alliance", treaty_table(as_host=False, tier=("Alliance", "everything: build, break, farm, animals, doors and containers"), guest_signed=True))], 2)
    compose("10-world-screen.png", "World settings (Customize)", [("427 x 240", world_screen()), ("320 x 240", world_screen(320, 240))], 2)
    report["glyphs missing from the default font (drawn by the unifont fallback in game)"] = sorted(font().missing)
    json.dump(report, open(os.path.join(out, "gui-report.json"), "w"), indent=1, ensure_ascii=False)


if __name__ == "__main__":
    os.makedirs(sys.argv[1], exist_ok=True)
    sheet(sys.argv[1])
