package io.github.alexlacy.dominion.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;

/** Text that fits a width in whatever font and GUI scale the player has: word wrap, and trimming with "...". */
final class Fit {
    private Fit() {}

    /** Word-wraps text to w pixels; a word longer than w is broken. */
    static List<String> wrap(Font font, String text, int w) {
        List<String> out = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (font.width(next) <= w) {
                line = next;
                continue;
            }
            if (!line.isEmpty()) out.add(line);
            line = word;
            while (font.width(line) > w && line.length() > 1) {
                int n = line.length() - 1;
                while (n > 1 && font.width(line.substring(0, n)) > w) n--;
                out.add(line.substring(0, n));
                line = line.substring(n);
            }
        }
        if (!line.isEmpty()) out.add(line);
        return out;
    }

    /** The text, cut short with "..." if it's wider than w pixels. */
    static String trim(Font font, String text, int w) {
        if (font.width(text) <= w) return text;
        String s = text;
        while (!s.isEmpty() && font.width(s + "...") > w) s = s.substring(0, s.length() - 1);
        return s + "...";
    }
}
