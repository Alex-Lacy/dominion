package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PrettyTest {
    private static String plain(String s) {
        return s.replaceAll("§.", "");
    }

    @Test
    void colouringNeverChangesTheWords() {
        String text = "Victory points (first to 10 wins):\n  Alex: 3\nYou: 3 VP\n  Dominion achievements:\n    [x] Surveyor: walk every region\n    [ ] Dominion: own 50 cells (12/50)\n  [ ] Fruit ||||......  apples, berries";
        assertEquals(text, plain(Pretty.report(text)));
    }

    @Test
    void titleGoldBoxesAndBars() {
        String out = Pretty.report("Diet: Hearty\n  [x] Grain |||||.....  bread\n  [ ] Fish ..........  cod");
        assertTrue(out.startsWith("§6Diet: Hearty"));
        assertTrue(out.contains("§a[x] "));
        assertTrue(out.contains("§8[ ] "));
        assertTrue(out.contains("§a|||||§8....."));
    }
}
