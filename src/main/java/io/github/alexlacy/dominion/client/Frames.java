package io.github.alexlacy.dominion.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The window and slot of Dominion's container screens, drawn with fills (no texture) to the same recipe as the
 * game's own: a raised panel, lit from the top left, and slots sunk into it.
 */
final class Frames {
    private Frames() {}

    static final int FACE = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, SHADE = 0xFF555555, EDGE = 0xFF000000;

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, FACE);
        g.fill(x + 1, y + 1, x + w - 3, y + 3, LIGHT);
        g.fill(x + 1, y + 1, x + 3, y + h - 3, LIGHT);
        g.fill(x + 3, y + h - 3, x + w - 1, y + h - 1, SHADE);
        g.fill(x + w - 3, y + 3, x + w - 1, y + h - 1, SHADE);
    }

    /** A slot whose item is drawn at x, y. */
    static void slot(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
        g.fill(x, y, x + 17, y + 17, LIGHT);
        g.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
    }
}
