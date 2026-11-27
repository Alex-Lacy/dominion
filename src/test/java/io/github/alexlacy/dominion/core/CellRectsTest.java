package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CellRectsTest {
    @Test
    void aBlockIsOneRectangle() {
        Map<CellPos, String> m = new HashMap<>();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) m.put(new CellPos(x, z), "a");
        var rects = CellRects.of(m);
        assertEquals(1, rects.size());
        assertEquals(new CellRects.Rect<>("a", -1, -1, 1, 1), rects.get(0));
    }

    @Test
    void rectanglesCoverExactlyTheCellsWithTheirOwners() {
        Random rnd = new Random(7);
        Map<CellPos, String> m = new HashMap<>();
        for (int i = 0; i < 400; i++) m.put(new CellPos(rnd.nextInt(20), rnd.nextInt(20)), rnd.nextBoolean() ? "a" : "b");
        Map<CellPos, String> covered = new HashMap<>();
        int total = 0;
        for (var r : CellRects.of(m)) {
            for (int x = r.x0(); x <= r.x1(); x++) for (int z = r.z0(); z <= r.z1(); z++) {
                assertEquals(null, covered.put(new CellPos(x, z), r.owner()), "overlap");
            }
            total += r.cells();
        }
        assertEquals(m, covered);
        assertEquals(new HashSet<>(m.keySet()).size(), total);
    }
}
