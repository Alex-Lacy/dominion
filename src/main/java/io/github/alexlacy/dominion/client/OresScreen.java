package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.planner.OreChoice;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * "Ores...": a checkbox for each ore vein type of a new Dominion world, all on by default. An ore that's off gets no
 * veins and leaves every tribute. Tin is listed only when a tin mod is installed.
 */
public final class OresScreen extends Screen {
    private final Screen parent;
    private final Set<String> off;
    private final boolean tin;

    /** @param off the parent's set of ores switched off, changed in place */
    public OresScreen(Screen parent, Set<String> off, boolean tinPresent) {
        super(Component.literal("Ores"));
        this.parent = parent;
        this.off = off;
        this.tin = tinPresent;
    }

    static String label(String ore) {
        return switch (ore) {
            case "redstone" -> "Redstone and emerald (one vein)";
            case "lapis" -> "Lapis lazuli";
            default -> Character.toUpperCase(ore.charAt(0)) + ore.substring(1);
        };
    }

    static String warning(String ore) {
        if (ore.equals("tin")) return "No tin will generate.";
        if (OreChoice.NO_OTHER_SOURCE.contains(ore)) return "No natural source; players will depend on villagers and loot.";
        return null;
    }

    private List<String> ores() {
        List<String> out = new ArrayList<>();
        for (String o : OreChoice.ORES) if (tin || !o.equals("tin")) out.add(o);
        return out;
    }

    @Override
    protected void init() {
        int x = width / 2 - 155, w = 310, y = 28, by = height - 28;
        addRenderableWidget(new StringWidget(x, 12, w, 12, title, font));
        // Rows close up on a short window so the last warning clears the buttons.
        List<String> ores = ores();
        int lines = ores.size();
        for (String o : ores) if (off.contains(o) && warning(o) != null) lines++;
        int step = Math.max(16, Math.min(22, (by - 8 - y) / Math.max(1, lines)));
        for (String ore : ores) {
            addRenderableWidget(Checkbox.builder(Component.literal(label(ore)), font).pos(x, y).selected(!off.contains(ore))
                    .onValueChange((box, on) -> {
                        if (on) off.remove(ore);
                        else off.add(ore);
                        rebuildWidgets();
                    }).build());
            y += step;
            String warn = warning(ore);
            if (off.contains(ore) && warn != null) {
                addRenderableWidget(new StringWidget(x + 24, y - step / 4, w - 24, 10, Component.literal(warn).withColor(0xFFD27D), font));
                y += Math.max(12, step - 6);
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(width / 2 - 75, by, 150, 20).build());
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
