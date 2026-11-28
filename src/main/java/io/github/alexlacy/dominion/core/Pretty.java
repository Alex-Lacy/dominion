package io.github.alexlacy.dominion.core;

/**
 * Adds simple colour (section-sign codes, drawn by the game's font) to the plain multi-line reports that
 * /claim score, /diet and the claim commands print, so they scan easily: the title gold, labels grey with
 * values white, ticked boxes green, unticked grey, and diet bars green on dark grey.
 */
public final class Pretty {
    private Pretty() {}

    public static final String GOLD = "§6", GREEN = "§a", RED = "§c", GREY = "§7", DARK = "§8", WHITE = "§f", AQUA = "§b", YELLOW = "§e";

    public static String report(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            out.append(i == 0 ? GOLD + lines[0] : line(lines[i]));
        }
        return out.toString();
    }

    static String line(String l) {
        int indent = 0;
        while (indent < l.length() && l.charAt(indent) == ' ') indent++;
        StringBuilder out = new StringBuilder(l.substring(0, indent));
        String rest = l.substring(indent);
        if (rest.startsWith("[x] ")) {
            out.append(GREEN).append("[x] ");
            rest = rest.substring(4);
        } else if (rest.startsWith("[ ] ")) {
            out.append(DARK).append("[ ] ");
            rest = rest.substring(4);
        }
        int colon = rest.indexOf(": ");
        if (colon > 0 && colon < 40) {
            out.append(rest.endsWith(":") ? YELLOW : GREY).append(rest, 0, colon + 1).append(WHITE).append(bars(rest.substring(colon + 1)));
        } else if (rest.endsWith(":")) {
            out.append(YELLOW).append(rest);
        } else {
            out.append(WHITE).append(bars(rest));
        }
        return out.toString();
    }

    /** "|||||....." diet bars: the filled part green, the rest dark grey. */
    static String bars(String s) {
        int a = s.indexOf('|');
        if (a < 0) return s;
        int b = a;
        while (b < s.length() && s.charAt(b) == '|') b++;
        int c = b;
        while (c < s.length() && s.charAt(c) == '.') c++;
        if (c - a != 10) return s;
        return s.substring(0, a) + GREEN + s.substring(a, b) + DARK + s.substring(b, c) + WHITE + s.substring(c);
    }

    public static String good(String s) { return GREEN + s; }

    public static String bad(String s) { return RED + s; }
}
