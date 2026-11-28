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
    private static final String[] KIND = {"Yours", "You can claim this now", "Wilderness", "Someone else's", "Stronghold commons", "Sea"};

    private ClaimMapPayload map;
    /** The claim table screen while it is open, so a fresh map redraws it instead of opening a new one. */
    static ClaimTableScreen current;
    private int selX, selZ;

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
        int size = Math.max(9, Math.min(16, (height - 40) / side));
        int gridW = side * size;
        int panelW = Math.min(170, Math.max(110, width - gridW - 30));
        int left = Math.max(6, (width - gridW - 10 - panelW) / 2);
        int top = Math.max(20, (height - gridW) / 2);
        addRenderableWidget(new StringWidget(left, top - 14, gridW, 12, Component.literal("Claim table: north is up. WASD or arrows move the map."), font));

        for (int dz = 0; dz < side; dz++) {
            for (int dx = 0; dx < side; dx++) {
                int cx = map.centreX() - map.radius() + dx, cz = map.centreZ() - map.radius() + dz;
                ClaimMapPayload.Cell cell = map.cells().get(dz * side + dx);
                boolean here = cx == map.hereX() && cz == map.hereZ();
                boolean sel = cx == selX && cz == selZ;
                String sym = here ? "@" : SYMBOL[cell.kind()];
                MutableComponent label = Component.literal(sym).withStyle(COLOUR[cell.kind()]);
                if (sel) label = label.withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE);
                Button b = Button.builder(label, btn -> select(cx, cz))
                        .bounds(left + dx * size, top + dz * size, size, size)
                        .tooltip(Tooltip.create(Component.literal(KIND[cell.kind()] + ": " + cell.biome() + (here ? " (you are here)" : ""))))
                        .build();
                addRenderableWidget(b);
            }
        }

        int px = left + gridW + 10, y = top;
        ClaimMapPayload.Cell cell = map.cell(selX, selZ);
        List<String> lines = new ArrayList<>();
        lines.add("Cell " + selX + ", " + selZ);
        if (cell != null) {
            lines.add(KIND[cell.kind()] + ": " + cell.biome());
            if (!cell.detail().isEmpty()) for (String para : cell.detail().split("\n")) lines.addAll(wrap(para, panelW));
        }
        if (!map.note().isEmpty()) {
            lines.add("");
            lines.addAll(wrap(map.note(), panelW));
        }
        for (String line : lines) {
            addRenderableWidget(new StringWidget(px, y, panelW, 10, Component.literal(line), font));
            y += 10;
        }
        y = Math.max(y + 6, top + gridW - 90);
        // Pan: the map shows 15 x 15 cells; big worlds are wider, so the arrows move it half a map at a time.
        int step = map.radius(), bw = (panelW - 8) / 5;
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
                .bounds(px + 4 * (bw + 2), y, panelW - 4 * (bw + 2), 20).tooltip(Tooltip.create(Component.literal("Centre the map on where you stand"))).build();
        addRenderableWidget(home);
        y += 24;
        boolean open = cell != null && cell.kind() == ClaimMapPayload.OPEN;
        boolean standingIn = selX == map.hereX() && selZ == map.hereZ();
        Button pay = Button.builder(Component.literal("Pay for this cell"), b -> ClientPacketDistributor.sendToServer(new ClaimPayPayload(selX, selZ)))
                .bounds(px, y, panelW, 20).build();
        pay.active = open && (map.canPay() || standingIn);
        if (open && !pay.active) pay.setTooltip(Tooltip.create(Component.literal("Stand at a claim table, or in the cell, to pay for it.")));
        addRenderableWidget(pay);
        y += 24;
        addRenderableWidget(new StringWidget(px, y, panelW, 10,
                Component.literal("■ yours  ").withStyle(ChatFormatting.GREEN)
                        .append(Component.literal("+ open  ").withStyle(ChatFormatting.YELLOW))
                        .append(Component.literal("■ taken").withStyle(ChatFormatting.RED)), font));
        y += 10;
        addRenderableWidget(new StringWidget(px, y, panelW, 10,
                Component.literal("· wild  ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("◆ stronghold  ").withStyle(ChatFormatting.LIGHT_PURPLE))
                        .append(Component.literal("~ sea").withStyle(ChatFormatting.BLUE)), font));
        y += 14;
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(px, y, panelW, 20).build());
    }

    /** A fresh map from the server (after panning or paying): redraw in place, no new screen, no flicker. */
    public void update(ClaimMapPayload fresh) {
        this.map = fresh;
        this.selX = fresh.selX();
        this.selZ = fresh.selZ();
        rebuildWidgets();
    }

    /** WASD and the arrow keys pan the map a few cells at a time. */
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int step = 3;
        switch (event.key()) {
            case 87, 265 -> pan(map.centreX(), map.centreZ() - step); // W, up
            case 83, 264 -> pan(map.centreX(), map.centreZ() + step); // S, down
            case 65, 263 -> pan(map.centreX() - step, map.centreZ()); // A, left
            case 68, 262 -> pan(map.centreX() + step, map.centreZ()); // D, right
            default -> {
                return super.keyPressed(event);
            }
        }
        return true;
    }

    private void pan(int centreX, int centreZ) {
        ClientPacketDistributor.sendToServer(new io.github.alexlacy.dominion.claims.ClaimViewPayload(centreX, centreZ, selX, selZ));
    }

    private void select(int cx, int cz) {
        selX = cx;
        selZ = cz;
        rebuildWidgets();
    }

    private List<String> wrap(String text, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(next) > w) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }
}
