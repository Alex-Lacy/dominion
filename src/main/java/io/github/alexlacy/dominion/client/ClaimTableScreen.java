package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.claims.ClaimMapPayload;
import io.github.alexlacy.dominion.claims.ClaimPayPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The claim table's map: a grid of the cells around the table. Click a cell to see its biome, owner or price;
 * Pay takes the price from your inventory. Built from plain widgets only.
 */
public final class ClaimTableScreen extends Screen {
    /** Frame colour for your land (other players' land is framed in their own colour). */
    private static final int MINE_FRAME = 0xFF55FF55;
    /** The same colours as section codes, for the text panel. */
    private static final String[] CODE = {"§a", "§e", "§7", "§c", "§d", "§9"};
    private static final String[] KIND = {"Yours", "You can claim this now", "Wilderness", "Someone else's", "Sea"};

    private ClaimMapPayload map;
    /** The claim table screen while it is open, so a fresh map redraws it instead of opening a new one. */
    static ClaimTableScreen current;
    private int selX, selZ;
    /** Info lines scrolled past (mouse wheel over the panel), and the panel's box for its backing and the wheel. */
    private int scroll;
    private int panelX0, panelY0, panelX1, panelY1;
    /** The price box pinned above the buttons (empty when the cell has no price). */
    private int priceY0, priceY1;
    /** The grid as last laid out, for drawing the biome colours and symbols over the cell buttons. */
    private int gridLeft, gridTop, cellSize;
    /** Zoom levels, cells each way (the server keeps to the same list). */
    private static final int[] ZOOMS = {4, 7, 10, 13};

    public ClaimTableScreen(ClaimMapPayload map) {
        super(Component.literal("Claim table"));
        this.map = map;
        this.selX = map.selX();
        this.selZ = map.selZ();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (current == this) current = null;
        super.removed();
    }

    @Override
    protected void init() {
        current = this;
        int side = map.side();
        // The map keeps one square box at every zoom: zooming changes how many cells fit in it, never the box or the
        // panel beside it. Cells are whole pixels, so the grid is centred in the box with at most a few pixels spare.
        int panelW = Math.min(170, Math.max(110, width / 3));
        int box = Math.max(side * 3, Math.min(height - 40, width - panelW - 30));
        int size = Math.max(3, box / side);
        int gridW = side * size;
        int left = Math.max(6, (width - box - 10 - panelW) / 2);
        int top = Math.max(20, (height - box) / 2);
        gridLeft = left + (box - gridW) / 2;
        gridTop = top + (box - gridW) / 2;
        cellSize = size;
        String title = map.picker() ? "Pick where to start: north is up. WASD or arrows move the map." : "Claims map: north is up. WASD or arrows move the map.";
        if (font.width(title) > box) title = map.picker() ? "Pick where to start (north is up)" : "Claims map (north is up)";
        addRenderableWidget(new StringWidget(left, top - 14, box, 12, Component.literal(title), font));
        // The cells aren't widgets of their own: hundreds of buttons, each drawn every frame, made the map lag. One
        // button covers the whole grid and takes the click (so the click goes the way a widget's always has); which
        // cell it landed on comes from where the mouse was. The cells are drawn over it in extractRenderState.
        addRenderableWidget(Button.builder(Component.empty(), b -> clickAt(lastClickX, lastClickY))
                .bounds(gridLeft, gridTop, gridW, gridW).build());

        int px = left + box + 10;
        ClaimMapPayload.Cell cell = map.cell(selX, selZ);
        // The buttons are pinned to the bottom of the map; the info above them scrolls if it doesn't fit.
        java.util.Map<String, Integer> owners = new java.util.LinkedHashMap<>();
        for (ClaimMapPayload.Cell c : map.cells()) if (c.kind() == ClaimMapPayload.OTHER && !c.owner().isEmpty()) owners.putIfAbsent(c.owner(), c.rgb());
        // The legend flows onto as many lines as the panel's width needs.
        List<MutableComponent> key = new ArrayList<>();
        key.add(Component.literal("\u25a1 yours").withStyle(ChatFormatting.GREEN));
        key.add(Component.literal(map.picker() ? "+ can found" : "+ open").withStyle(ChatFormatting.YELLOW));
        key.add(Component.literal("A others").withStyle(ChatFormatting.RED));
        key.add(Component.literal("@ you").withStyle(ChatFormatting.WHITE));
        if (map.picker()) key.add(Component.literal("\u25c6 ore").withStyle(ChatFormatting.AQUA));
        key.add(Component.literal("colour: biome").withStyle(ChatFormatting.GRAY));
        List<MutableComponent> legend = new ArrayList<>();
        for (MutableComponent item : key) {
            MutableComponent last = legend.isEmpty() ? null : legend.get(legend.size() - 1);
            if (last != null && font.width(last) + font.width("  ") + font.width(item) <= panelW) last.append("  ").append(item);
            else legend.add(Component.literal("").append(item));
        }
        int buttons = 24 + 24 + (map.canPay() ? 24 : 0) + legend.size() * 10 + (owners.isEmpty() ? 0 : 10) + 4 + 20;
        int bottom = Math.max(top + box, Math.min(height - 6, top + box + 20));
        // An open cell's price, and what of it you still lack, are pinned above the buttons: never scrolled away.
        boolean open = !map.picker() && cell != null && cell.kind() == ClaimMapPayload.OPEN;
        boolean lacking = open && !cell.need().isEmpty();
        List<String> pinned = new ArrayList<>();
        if (open) {
            int room = Math.max(2, Math.min(5, (height - 6 - (top + 50) - buttons - 8) / 10));
            List<String> need = clip(wrap(lacking ? "§cStill needed:§f " + cell.need() + "." : "§aYou have everything.", panelW), Math.max(1, room / 2), panelW);
            pinned.addAll(clip(wrap("§7Price:§6 " + cell.price() + ".", panelW), Math.max(1, room - need.size()), panelW));
            pinned.addAll(need);
        }
        int pinH = pinned.isEmpty() ? 0 : pinned.size() * 10 + 8;
        buttons += pinH;
        int btnTop = Math.max(top + 50, bottom - buttons);
        // Section colour codes (§) from the server colour the text; wrap() carries a colour onto the next line.
        // Paragraphs are kept apart so a blank-ish gap can be drawn between them.
        List<List<String>> paras = new ArrayList<>();
        paras.add(List.of("§fCell " + selX + ", " + selZ + (selX == map.hereX() && selZ == map.hereZ() ? " (you are here)" : "")));
        if (cell != null) {
            List<String> head = new ArrayList<>(wrap(CODE[cell.kind()] + (cell.kind() == ClaimMapPayload.OTHER && !cell.owner().isEmpty() ? cell.owner() + "'s land" : kindName(cell.kind())), panelW));
            head.addAll(wrap("§7Biome: §f" + cell.biome(), panelW));
            paras.add(head);
            if (!cell.detail().isEmpty()) for (String para : cell.detail().split("\n")) paras.add(wrap(brighten(para), panelW));
        }
        if (!map.note().isEmpty()) paras.add(wrap(map.note(), panelW));
        List<String> lines = new ArrayList<>();
        for (List<String> p : paras) {
            if (!lines.isEmpty()) lines.add(null); // a small gap between paragraphs
            lines.addAll(p);
        }
        int textBottom = btnTop - 6;
        scroll = Math.max(0, Math.min(scroll, lines.size() - 1));
        int y = top;
        for (int i = scroll; i < lines.size(); i++) {
            String line = lines.get(i);
            int h = line == null ? 4 : 10;
            boolean last = y + h + 10 > textBottom && i < lines.size() - 1;
            if (last) {
                addRenderableWidget(new StringWidget(px, y, panelW, 10, Component.literal("\u25bc scroll for more").withStyle(ChatFormatting.DARK_GRAY), font));
                break;
            }
            if (line != null) addRenderableWidget(new StringWidget(px, y, panelW, 10, Component.literal(line), font));
            y += h;
        }
        if (scroll > 0) addRenderableWidget(new StringWidget(px + panelW - 10, top, 10, 10, Component.literal("\u25b2").withStyle(ChatFormatting.DARK_GRAY), font));
        panelX0 = px - 4;
        panelY0 = top - 4;
        panelX1 = px + panelW + 4;
        panelY1 = textBottom + 2;
        y = btnTop;
        priceY0 = priceY1 = 0;
        if (!pinned.isEmpty()) {
            priceY0 = y - 2;
            priceY1 = y + pinned.size() * 10 + 2;
            Tooltip full = Tooltip.create(Component.literal("Price: " + cell.price() + "." + (lacking ? "\nStill needed: " + cell.need() + "." : "")));
            for (String line : pinned) {
                StringWidget w = new StringWidget(px, y, panelW, 10, Component.literal(line), font);
                w.setTooltip(full);
                addRenderableWidget(w);
                y += 10;
            }
            y += 8;
        }
        // Pan: big worlds are wider than the map, so the arrows move it half a map at a time; - and + zoom.
        int step = map.radius(), bw = (panelW - 12) / 7;
        String[] arrows = {"\u2190", "\u2191", "\u2193", "\u2192"};
        int[][] moves = {{-step, 0}, {0, -step}, {0, step}, {step, 0}};
        String[] names = {"West", "North", "South", "East"};
        for (int i = 0; i < 4; i++) {
            int mx = moves[i][0], mz = moves[i][1];
            Button arrow = Button.builder(Component.literal(arrows[i]), b -> pan(map.centreX() + mx, map.centreZ() + mz))
                    .bounds(px + i * (bw + 2), y, bw, 20).tooltip(Tooltip.create(Component.literal("Move the map " + names[i].toLowerCase()))).build();
            addRenderableWidget(arrow);
        }
        Button home = Button.builder(Component.literal("@"), b -> pan(map.hereX(), map.hereZ()))
                .bounds(px + 4 * (bw + 2), y, bw, 20).tooltip(Tooltip.create(Component.literal("Centre the map on where you stand"))).build();
        addRenderableWidget(home);
        Button out = Button.builder(Component.literal("-"), b -> zoom(1))
                .bounds(px + 5 * (bw + 2), y, bw, 20).tooltip(Tooltip.create(Component.literal("Zoom out: see more cells (or press -)"))).build();
        out.active = zoomIndex() < ZOOMS.length - 1;
        addRenderableWidget(out);
        Button in = Button.builder(Component.literal("+"), b -> zoom(-1))
                .bounds(px + 6 * (bw + 2), y, panelW - 6 * (bw + 2), 20).tooltip(Tooltip.create(Component.literal("Zoom in: bigger cells (or press +)"))).build();
        in.active = zoomIndex() > 0;
        addRenderableWidget(in);
        y += 24;
        if (map.picker()) {
            boolean land = cell != null && cell.kind() != ClaimMapPayload.SEA && cell.kind() != ClaimMapPayload.OTHER;
            Button go = Button.builder(Component.literal("Start here"), b -> {
                        ClientPacketDistributor.sendToServer(new io.github.alexlacy.dominion.claims.ClaimActionPayload(
                                io.github.alexlacy.dominion.claims.ClaimActionPayload.START, selX, selZ));
                        onClose();
                    })
                    .bounds(px, y, panelW, 20).build();
            go.active = land;
            if (!land) go.setTooltip(Tooltip.create(Component.literal("Pick a wilderness cell on land.")));
            addRenderableWidget(go);
            y += 24;
        } else {
            boolean standingIn = selX == map.hereX() && selZ == map.hereZ();
            boolean inReach = map.canPay() || standingIn;
            Button pay = Button.builder(Component.literal("Pay for this cell"), b -> ClientPacketDistributor.sendToServer(new ClaimPayPayload(selX, selZ)))
                    .bounds(px, y, panelW, 20).build();
            // Greyed unless pressing it would work: the button never looks like a yes when the answer is no.
            pay.active = open && inReach && !lacking;
            if (open && !inReach) pay.setTooltip(Tooltip.create(Component.literal("Stand at a claim table, or in the cell, to pay for it.")));
            else if (lacking) pay.setTooltip(Tooltip.create(Component.literal("Still needed: " + cell.need() + ".")));
            addRenderableWidget(pay);
            y += 24;
        }
        if (map.canPay()) {
            addRenderableWidget(Button.builder(Component.literal("Deed tray"), b -> ClientPacketDistributor.sendToServer(io.github.alexlacy.dominion.claims.ClaimTrayPayload.INSTANCE))
                    .bounds(px, y, panelW, 20).tooltip(Tooltip.create(Component.literal("Deeds you buy here wait in the tray. Sneak and right-click the table to open it too."))).build());
            y += 24;
        }
        for (MutableComponent line : legend) {
            addRenderableWidget(new StringWidget(px, y, panelW, 10, line, font));
            y += 10;
        }
        // Whose land is on this map, each name in its territory colour.
        if (!owners.isEmpty()) {
            MutableComponent who = Component.literal("");
            for (var e : owners.entrySet()) {
                int rgb = e.getValue();
                who.append(Component.literal(e.getKey() + "  ").withStyle(st -> st.withColor(net.minecraft.network.chat.TextColor.fromRgb(rgb))));
            }
            addRenderableWidget(new StringWidget(px, y, panelW, 10, who, font));
            y += 10;
        }
        y += 4;
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(px, y, panelW, 20).build());
    }

    private String kindName(int kind) {
        if (map.picker() && kind == ClaimMapPayload.OPEN) return "Far enough from others to found";
        if (map.picker() && kind == ClaimMapPayload.WILD) return "Too close to others to found";
        return KIND[kind];
    }

    /** A fresh map from the server (after panning or paying): redraw in place, no new screen, no flicker. */
    public void update(ClaimMapPayload fresh) {
        this.map = fresh;
        this.selX = fresh.selX();
        this.selZ = fresh.selZ();
        rebuild();
    }

    /**
     * Rebuild the widgets without any focused. After a key press the screen focuses its first widget (the
     * top-left cell), which showed as a highlighted cell the arrow keys then seemed to steer.
     */
    private void rebuild() {
        rebuildWidgets();
        setFocused(null);
    }

    /** No first widget focused when opened by a key either (see rebuild). */
    @Override
    protected void setInitialFocus() {}

    private int zoomIndex() {
        for (int i = 0; i < ZOOMS.length; i++) if (ZOOMS[i] >= map.radius()) return i;
        return ZOOMS.length - 1;
    }

    /** +1 zooms out (more cells), -1 in. */
    private void zoom(int dir) {
        int i = Math.max(0, Math.min(ZOOMS.length - 1, zoomIndex() + dir));
        if (ZOOMS[i] == map.radius()) return;
        ClientPacketDistributor.sendToServer(new io.github.alexlacy.dominion.claims.ClaimViewPayload(map.centreX(), map.centreZ(), selX, selZ, ZOOMS[i]));
    }

    /**
     * The cells, drawn flat over their (click-only) buttons: each filled with its biome's colour, framed if it is
     * someone's, corner-marked if you can claim it. Every mark is picked to stand out from the colour under it.
     */
    @Override
    public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractRenderState(g, mouseX, mouseY, partial);
        int side = map.side(), size = cellSize;
        if (size <= 0) return;
        boolean big = size >= 9;
        for (int dz = 0; dz < side; dz++) {
            for (int dx = 0; dx < side; dx++) {
                ClaimMapPayload.Cell cell = map.cells().get(dz * side + dx);
                int cx = map.centreX() - map.radius() + dx, cz = map.centreZ() - map.radius() + dz;
                int x = gridLeft + dx * size, y = gridTop + dz * size;
                boolean owned = cell.kind() == ClaimMapPayload.OTHER && !cell.owner().isEmpty();
                boolean mine = cell.kind() == ClaimMapPayload.MINE;
                boolean here = cx == map.hereX() && cz == map.hereZ();
                int biome = cell.biomeRgb() & 0xFFFFFF;
                boolean light = light(biome);
                // Flat: the button underneath is covered whole; a one-pixel dark line keeps big cells apart.
                int w = big ? size - 1 : size;
                g.fill(x, y, x + size, y + size, 0xFF16161A);
                g.fill(x, y, x + w, y + w, 0xFF000000 | biome);
                // Land that's someone's gets a frame in their colour (yours in green), so territories read at any zoom.
                if (owned || mine) {
                    int frame = owned ? 0xFF000000 | (cell.rgb() & 0xFFFFFF) : MINE_FRAME;
                    g.outline(x, y, w, w, frame);
                    if (big) g.outline(x + 1, y + 1, w - 2, w - 2, frame);
                } else if (cell.kind() == ClaimMapPayload.OPEN) {
                    // Land you can claim now: corner marks, at every zoom.
                    int mark = light ? 0xFF7A4E00 : 0xFFFFE040, len = Math.max(2, w / 3);
                    for (int c = 0; c < 4; c++) {
                        int ex = (c & 1) == 0 ? x : x + w - len, ey = (c & 2) == 0 ? y : y + w - 1;
                        g.fill(ex, ey, ex + len, ey + 1, mark);
                        ex = (c & 1) == 0 ? x : x + w - 1;
                        ey = (c & 2) == 0 ? y : y + w - len;
                        g.fill(ex, ey, ex + 1, ey + len, mark);
                    }
                }
                // An ore vein (start map only): a gem in the middle of the cell, dark-edged so it shows on any biome
                // colour, and as big as the cell allows so it reads at every zoom.
                int markR = Math.max(1, Math.min(4, (w - 3) / 4));
                // The guaranteed ancient city (start map only): a sculk-dark ring with a glowing core, beside the
                // gem if a vein runs there too.
                if (cell.city()) city(g, x + (cell.vein() ? w / 4 : w / 2), y + (cell.vein() ? w / 4 : w / 2), markR);
                if (cell.vein()) gem(g, x + w / 2 + (cell.city() ? w / 4 : 0), y + w / 2 + (cell.city() ? w / 4 : 0), markR);
                if (big) {
                    // Someone else's land shows their initial, so neighbours are told apart by more than colour.
                    // An ore cell's gem takes the middle; its corner marks still say it's open.
                    String sym = here ? "@" : owned ? cell.owner().substring(0, 1).toUpperCase(java.util.Locale.ROOT)
                            : cell.vein() || cell.city() ? "" : cell.kind() == ClaimMapPayload.OPEN ? "+" : "";
                    if (!sym.isEmpty()) g.text(font, sym, x + (w - font.width(sym)) / 2 + 1, y + (w - 8) / 2 + 1, light ? 0xFF202020 : 0xFFFFFFFF, !light);
                } else if (here) {
                    g.fill(x + size / 2 - 1, y + size / 2 - 1, x + size / 2 + 1, y + size / 2 + 1, light ? 0xFF202020 : 0xFFFFFFFF);
                }
                if (cx == selX && cz == selZ) g.outline(x - 1, y - 1, size + 2, size + 2, 0xFFFFFFFF);
                else if (mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size) g.outline(x, y, size, size, 0xFFC0C0C0);
            }
        }
        hoverLabel(g, mouseX, mouseY);
    }

    /** A diamond of half-width r centred on cx, cy: a dark edge, then a bright cyan gem with a white glint. */
    private static void gem(net.minecraft.client.gui.GuiGraphicsExtractor g, int cx, int cy, int r) {
        diamond(g, cx, cy, r + 1, 0xFF0A0A14);
        diamond(g, cx, cy, r, 0xFF40F0FF);
        if (r >= 2) g.fill(cx - 1, cy - r + 1, cx, cy - r + 2, 0xFFFFFFFF);
    }

    /** A square ring of half-width r centred on cx, cy: dark edge, sculk teal, and a glowing echo-shard core. */
    private static void city(net.minecraft.client.gui.GuiGraphicsExtractor g, int cx, int cy, int r) {
        g.fill(cx - r - 1, cy - r - 1, cx + r + 2, cy + r + 2, 0xFF0A0A14);
        g.fill(cx - r, cy - r, cx + r + 1, cy + r + 1, 0xFF0F6B6B);
        if (r >= 2) g.fill(cx - r + 1, cy - r + 1, cx + r, cy + r, 0xFF052A30);
        g.fill(cx, cy, cx + 1, cy + 1, 0xFF7FFFF0);
        if (r >= 3) g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF29DFD0);
    }

    private static void diamond(net.minecraft.client.gui.GuiGraphicsExtractor g, int cx, int cy, int r, int colour) {
        for (int i = -r; i <= r; i++) {
            int half = r - Math.abs(i);
            g.fill(cx - half, cy + i, cx + half + 1, cy + i + 1, colour);
        }
    }

    /** The cell under the mouse, as {cellX, cellZ}, or null when the mouse isn't over the grid. */
    private int @org.jspecify.annotations.Nullable [] cellUnder(double mouseX, double mouseY) {
        int side = map.side();
        if (cellSize <= 0 || mouseX < gridLeft || mouseY < gridTop) return null;
        int dx = (int) ((mouseX - gridLeft) / cellSize), dz = (int) ((mouseY - gridTop) / cellSize);
        if (dx >= side || dz >= side) return null;
        return new int[] {map.centreX() - map.radius() + dx, map.centreZ() - map.radius() + dz};
    }

    /** What the hovered cell is, in a small box by the mouse (drawn, so the cells needn't be widgets). */
    private void hoverLabel(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int[] at = cellUnder(mouseX, mouseY);
        if (at == null) return;
        ClaimMapPayload.Cell cell = map.cell(at[0], at[1]);
        if (cell == null) return;
        boolean owned = cell.kind() == ClaimMapPayload.OTHER && !cell.owner().isEmpty();
        boolean here = at[0] == map.hereX() && at[1] == map.hereZ();
        List<String> lines = new ArrayList<>();
        lines.add((owned ? cell.owner() + "'s land" : kindName(cell.kind())) + (here ? " (you are here)" : ""));
        lines.add(cell.biome());
        if (cell.vein()) lines.add("\u25c6 an ore vein runs here");
        if (cell.city()) lines.add("\u25a3 an ancient city lies deep below");
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        int bx = mouseX + 10, by = mouseY - 4, bh = lines.size() * 10 + 4;
        if (bx + w + 6 > width) bx = mouseX - w - 12;
        if (by + bh > height) by = height - bh;
        g.fill(bx - 2, by - 2, bx + w + 4, by + bh, 0xF0100010);
        g.outline(bx - 2, by - 2, w + 6, bh + 2, 0xFF5000A0);
        for (int i = 0; i < lines.size(); i++) {
            int colour = i == 0 ? 0xFFFFFFFF : lines.get(i).startsWith("\u25c6") ? 0xFF40F0FF : 0xFFB0B0B0;
            g.text(font, lines.get(i), bx + 1, by + 1 + i * 10, colour, true);
        }
    }

    /** Where the last click was, for the grid button to find its cell. */
    private double lastClickX, lastClickY;

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        lastClickX = event.x();
        lastClickY = event.y();
        io.github.alexlacy.dominion.Dominion.LOGGER.debug("Dominion: claims map mouse button {} at {}, {}", event.button(), event.x(), event.y());
        return super.mouseClicked(event, doubleClick);
    }

    /** A click on the grid selects that cell. A failure is logged, never thrown out of the click. */
    private void clickAt(double x, double y) {
        try {
            int[] at = cellUnder(x, y);
            io.github.alexlacy.dominion.Dominion.LOGGER.debug("Dominion: claims map click at {}, {} (grid {}, {}, cell size {}) -> {}", x, y, gridLeft, gridTop, cellSize,
                    at == null ? "outside the grid" : at[0] + ", " + at[1]);
            if (at != null && map.cell(at[0], at[1]) != null) select(at[0], at[1]);
        } catch (RuntimeException e) {
            io.github.alexlacy.dominion.Dominion.LOGGER.error("Dominion: claims map click at {}, {} failed", x, y, e);
        }
    }

    /** Whether a colour is light enough that marks on it should be dark. */
    static boolean light(int rgb) {
        return 0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF) > 150;
    }

    /** At most max lines; when cut, the last one ends in "..." (the tooltip has the whole text). */
    private List<String> clip(List<String> lines, int max, int w) {
        if (lines.size() <= max) return lines;
        List<String> out = new ArrayList<>(lines.subList(0, max));
        String last = out.get(max - 1);
        while (last.length() > 4 && font.width(last + "...") > w) last = last.substring(0, last.length() - 1);
        out.set(max - 1, last + "...");
        return out;
    }

    /**
     * WASD (or whatever the movement keys are bound to) and the arrow keys pan the map a few cells at a time.
     * Handled before Screen.keyPressed, whose arrow keys would otherwise move button focus.
     */
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int z = io.github.alexlacy.dominion.core.PanKeys.zoom(event.keycode());
        if (z != 0) {
            zoom(z);
            return true;
        }
        int[] d = io.github.alexlacy.dominion.core.PanKeys.direction(event.keycode(), 3);
        if (d == null) {
            var o = net.minecraft.client.Minecraft.getInstance().options;
            if (o.keyUp.matches(event)) d = new int[] {0, -3};
            else if (o.keyDown.matches(event)) d = new int[] {0, 3};
            else if (o.keyLeft.matches(event)) d = new int[] {-3, 0};
            else if (o.keyRight.matches(event)) d = new int[] {3, 0};
        }
        if (d == null) return super.keyPressed(event);
        pan(map.centreX() + d[0], map.centreZ() + d[1]);
        return true;
    }

    private void pan(int centreX, int centreZ) {
        ClientPacketDistributor.sendToServer(new io.github.alexlacy.dominion.claims.ClaimViewPayload(centreX, centreZ, selX, selZ, map.radius()));
    }

    private void select(int cx, int cz) {
        scroll = 0;
        selX = cx;
        selZ = cz;
        rebuild();
    }

    /** A dark backing behind the info text so it reads over any world. */
    @Override
    public void extractBackground(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractBackground(g, mouseX, mouseY, partial);
        if (panelX1 > panelX0) g.fill(panelX0, panelY0, panelX1, panelY1, 0xC8101014);
        if (priceY1 > priceY0) {
            g.fill(panelX0, priceY0 - 2, panelX1, priceY1, 0xE0101014);
            g.fill(panelX0, priceY0 - 2, panelX1, priceY0 - 1, 0xFFD4A017);
        }
    }

    /** The wheel over the info panel scrolls it. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= panelX0 && mouseX < panelX1 && mouseY >= panelY0 && mouseY < panelY1 && scrollY != 0) {
            scroll = Math.max(0, scroll + (scrollY < 0 ? 2 : -2));
            rebuild();
            return true;
        }
        // The wheel over the map zooms it.
        if (cellUnder(mouseX, mouseY) != null && scrollY != 0) {
            zoom(scrollY < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Grey body text a shade lighter, and a biome section's name ("forest (60%):") in white so sections stand apart. */
    static String brighten(String para) {
        var m = java.util.regex.Pattern.compile("^(?:§7)?([a-z][a-z ]* \\(\\d+%\\):)(.*)$").matcher(para);
        if (m.matches()) return "§f" + m.group(1) + "§7" + m.group(2);
        return para;
    }

    /** Word-wraps to the panel width, starting each new line with the colour the last one ended in. */
    private List<String> wrap(String text, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(next) > w) {
                out.add(line.toString());
                line = new StringBuilder(lastColour(line) + word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }

    static String lastColour(CharSequence s) {
        for (int i = s.length() - 2; i >= 0; i--) {
            if (s.charAt(i) == '§') return "§" + s.charAt(i + 1);
        }
        return "";
    }
}
