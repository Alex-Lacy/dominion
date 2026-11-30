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
    private static final String[] SYMBOL = {"■", "+", "·", "■", "◆", "~"};
    private static final ChatFormatting[] COLOUR = {ChatFormatting.GREEN, ChatFormatting.YELLOW, ChatFormatting.GRAY,
            ChatFormatting.RED, ChatFormatting.LIGHT_PURPLE, ChatFormatting.BLUE};
    /** The same colours as section codes, for the text panel. */
    private static final String[] CODE = {"§a", "§e", "§7", "§c", "§d", "§9"};
    private static final String[] KIND = {"Yours", "You can claim this now", "Wilderness", "Someone else's", "Stronghold commons", "Sea"};

    private ClaimMapPayload map;
    /** The claim table screen while it is open, so a fresh map redraws it instead of opening a new one. */
    static ClaimTableScreen current;
    private int selX, selZ;
    /** Info lines scrolled past (mouse wheel over the panel), and the panel's box for its backing and the wheel. */
    private int scroll;
    private int panelX0, panelY0, panelX1, panelY1;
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
        int size = Math.max(5, Math.min(16, (height - 40) / side));
        int gridW = side * size;
        int panelW = Math.min(170, Math.max(110, width - gridW - 30));
        int left = Math.max(6, (width - gridW - 10 - panelW) / 2);
        int top = Math.max(20, (height - gridW) / 2);
        gridLeft = left;
        gridTop = top;
        cellSize = size;
        String title = map.picker() ? "Pick where to start: north is up. WASD or arrows move the map." : "Claims map: north is up. WASD or arrows move the map.";
        if (font.width(title) > gridW) title = map.picker() ? "Pick where to start (north is up)" : "Claims map (north is up)";
        addRenderableWidget(new StringWidget(left, top - 14, gridW, 12, Component.literal(title), font));

        for (int dz = 0; dz < side; dz++) {
            for (int dx = 0; dx < side; dx++) {
                int cx = map.centreX() - map.radius() + dx, cz = map.centreZ() - map.radius() + dz;
                ClaimMapPayload.Cell cell = map.cells().get(dz * side + dx);
                boolean here = cx == map.hereX() && cz == map.hereZ();
                boolean owned = cell.kind() == ClaimMapPayload.OTHER && !cell.owner().isEmpty();
                // The label is drawn over the biome colour in extractRenderState; the button only takes the click.
                Button b = Button.builder(Component.empty(), btn -> select(cx, cz))
                        .bounds(left + dx * size, top + dz * size, size, size)
                        .tooltip(Tooltip.create(Component.literal((cell.kind() == ClaimMapPayload.OTHER && owned ? cell.owner() + "'s land" : kindName(cell.kind()))
                                + ": " + cell.biome() + (here ? " (you are here)" : ""))))
                        .build();
                addRenderableWidget(b);
            }
        }

        int px = left + gridW + 10;
        ClaimMapPayload.Cell cell = map.cell(selX, selZ);
        // The buttons are pinned to the bottom of the map; the info above them scrolls if it doesn't fit.
        java.util.Map<String, Integer> owners = new java.util.LinkedHashMap<>();
        for (ClaimMapPayload.Cell c : map.cells()) if (c.kind() == ClaimMapPayload.OTHER && !c.owner().isEmpty()) owners.putIfAbsent(c.owner(), c.rgb());
        int buttons = 24 + 24 + (map.canPay() ? 24 : 0) + 20 + (owners.isEmpty() ? 0 : 10) + 4 + 20;
        int bottom = Math.max(top + gridW, Math.min(height - 6, top + gridW + 20));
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
            boolean open = cell != null && cell.kind() == ClaimMapPayload.OPEN;
            boolean standingIn = selX == map.hereX() && selZ == map.hereZ();
            Button pay = Button.builder(Component.literal("Pay for this cell"), b -> ClientPacketDistributor.sendToServer(new ClaimPayPayload(selX, selZ)))
                    .bounds(px, y, panelW, 20).build();
            pay.active = open && (map.canPay() || standingIn);
            if (open && !pay.active) pay.setTooltip(Tooltip.create(Component.literal("Stand at a claim table, or in the cell, to pay for it.")));
            addRenderableWidget(pay);
            y += 24;
        }
        if (map.canPay()) {
            addRenderableWidget(Button.builder(Component.literal("Deed tray"), b -> ClientPacketDistributor.sendToServer(io.github.alexlacy.dominion.claims.ClaimTrayPayload.INSTANCE))
                    .bounds(px, y, panelW, 20).tooltip(Tooltip.create(Component.literal("Deeds you buy here wait in the tray. Sneak and right-click the table to open it too."))).build());
            y += 24;
        }
        addRenderableWidget(new StringWidget(px, y, panelW, 10,
                Component.literal("■ yours  ").withStyle(ChatFormatting.GREEN)
                        .append(Component.literal(map.picker() ? "+ can found  " : "+ open  ").withStyle(ChatFormatting.YELLOW))
                        .append(Component.literal("A others").withStyle(ChatFormatting.RED)), font));
        y += 10;
        addRenderableWidget(new StringWidget(px, y, panelW, 10,
                Component.literal("· wild  ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("~ sea  ").withStyle(ChatFormatting.BLUE))
                        .append(Component.literal(map.picker() ? "\u2726 ore  " : "").withStyle(ChatFormatting.AQUA))
                        .append(Component.literal("tint: biome").withStyle(ChatFormatting.DARK_GREEN)), font));
        y += 10;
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

    /** The cells: each tinted by its biome, with its symbol (or owner's initial) on top; the selected cell outlined. */
    @Override
    public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        super.extractRenderState(g, mouseX, mouseY, partial);
        int side = map.side(), size = cellSize;
        if (size <= 0) return;
        for (int dz = 0; dz < side; dz++) {
            for (int dx = 0; dx < side; dx++) {
                ClaimMapPayload.Cell cell = map.cells().get(dz * side + dx);
                int cx = map.centreX() - map.radius() + dx, cz = map.centreZ() - map.radius() + dz;
                int x = gridLeft + dx * size, y = gridTop + dz * size;
                boolean owned = cell.kind() == ClaimMapPayload.OTHER && !cell.owner().isEmpty();
                boolean mine = cell.kind() == ClaimMapPayload.MINE;
                boolean here = cx == map.hereX() && cz == map.hereZ();
                int inset = size >= 9 ? 1 : 0;
                g.fill(x + inset, y + inset, x + size - inset, y + size - inset, 0xB0000000 | (cell.biomeRgb() & 0xFFFFFF));
                // Land that's someone's gets a frame in their colour (yours in green), so territories read at any zoom.
                if (owned || mine) {
                    int frame = 0xFF000000 | (owned ? cell.rgb() & 0xFFFFFF : 0x55FF55);
                    g.outline(x + inset, y + inset, size - 2 * inset, size - 2 * inset, frame);
                }
                if (size >= 9) {
                    // Someone else's land shows their initial in their territory colour, so neighbours are told apart.
                    String sym = here ? "@" : owned ? cell.owner().substring(0, 1).toUpperCase(java.util.Locale.ROOT)
                            : cell.vein() ? "\u2726" : SYMBOL[cell.kind()];
                    Integer c = owned ? Integer.valueOf(cell.rgb()) : COLOUR[cell.kind()].getColor();
                    int colour = here ? 0xFFFFFFFF : 0xFF000000 | (c == null ? 0xFFFFFF : c & 0xFFFFFF);
                    g.text(font, sym, x + (size - font.width(sym)) / 2 + 1, y + (size - 8) / 2 + 1, colour, true);
                } else if (here) {
                    g.fill(x + size / 2 - 1, y + size / 2 - 1, x + size / 2 + 1, y + size / 2 + 1, 0xFFFFFFFF);
                }
                if (cx == selX && cz == selZ) g.outline(x - 1, y - 1, size + 2, size + 2, 0xFFFFFFFF);
                else if (mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size) g.outline(x, y, size, size, 0xFFC0C0C0);
            }
        }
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
        int span = map.side() * cellSize;
        if (mouseX >= gridLeft && mouseX < gridLeft + span && mouseY >= gridTop && mouseY < gridTop + span && scrollY != 0) {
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
