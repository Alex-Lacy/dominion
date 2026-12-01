package io.github.alexlacy.dominion.core;

import java.util.Collection;
import java.util.Locale;

/**
 * Sixteen territory colours that stay easy to tell apart (after Sasha Trubetskoy's list of distinct colours), one
 * per player. No blues: they read as ocean on the map, so blue, cyan and navy became rose, coral and mint. Used for the territory outline, the claim table and the web map. Past sixteen players colours repeat.
 */
public final class PlayerColours {
    private static final int[] RGB = {
            0xE6194B, 0xFF1493, 0x3CB44B, 0xFFE119, 0xF58231, 0x911EB4, 0xFF7F7F, 0xF032E6,
            0xBFEF45, 0xFABED4, 0x469990, 0xDCBEFF, 0x9A6324, 0x800000, 0xAAFFC3, 0xFFFFFF};
    private static final String[] NAME = {
            "red", "rose", "green", "yellow", "orange", "purple", "coral", "magenta",
            "lime", "pink", "teal", "lavender", "brown", "maroon", "mint", "white"};

    private PlayerColours() {}

    public static int count() {
        return RGB.length;
    }

    public static int rgb(int index) {
        return RGB[Math.floorMod(index, RGB.length)];
    }

    public static String name(int index) {
        return NAME[Math.floorMod(index, NAME.length)];
    }

    /** The index of a colour name, or -1. */
    public static int byName(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (int i = 0; i < NAME.length; i++) if (NAME[i].equals(n)) return i;
        return -1;
    }

    /** The first colour nobody has; when all sixteen are taken, the least used one. */
    public static int nextFree(Collection<Integer> used) {
        int[] uses = new int[RGB.length];
        for (int u : used) uses[Math.floorMod(u, RGB.length)]++;
        int best = 0;
        for (int i = 1; i < uses.length; i++) if (uses[i] < uses[best]) best = i;
        return best;
    }

    public static String names() {
        return String.join(", ", NAME);
    }
}
