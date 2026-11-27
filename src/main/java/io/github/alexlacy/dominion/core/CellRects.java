package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Covers each owner's cells with few rectangles, for drawing territories on maps: runs along x in each row,
 * then runs with the same span stacked down consecutive rows are merged. Coordinates are in cells, inclusive.
 */
public final class CellRects {
    public record Rect<K>(K owner, int x0, int z0, int x1, int z1) {
        public int cells() {
            return (x1 - x0 + 1) * (z1 - z0 + 1);
        }
    }

    private CellRects() {}

    public static <K> List<Rect<K>> of(Map<CellPos, K> cells) {
        List<CellPos> sorted = new ArrayList<>(cells.keySet());
        sorted.sort(Comparator.comparingInt(CellPos::z).thenComparingInt(CellPos::x));
        // Row runs.
        List<Rect<K>> runs = new ArrayList<>();
        Rect<K> cur = null;
        for (CellPos c : sorted) {
            K o = cells.get(c);
            if (cur != null && cur.z0() == c.z() && cur.x1() + 1 == c.x() && Objects.equals(cur.owner(), o)) {
                cur = new Rect<>(o, cur.x0(), cur.z0(), c.x(), cur.z1());
            } else {
                if (cur != null) runs.add(cur);
                cur = new Rect<>(o, c.x(), c.z(), c.x(), c.z());
            }
        }
        if (cur != null) runs.add(cur);
        // Stack runs with the same owner and span on consecutive rows.
        Map<String, Rect<K>> open = new HashMap<>();
        List<Rect<K>> out = new ArrayList<>();
        for (Rect<K> r : runs) {
            String key = r.owner() + "|" + r.x0() + "|" + r.x1();
            Rect<K> above = open.get(key);
            if (above != null && above.z1() + 1 == r.z0()) {
                open.put(key, new Rect<>(r.owner(), r.x0(), above.z0(), r.x1(), r.z0()));
            } else {
                if (above != null) out.add(above);
                open.put(key, r);
            }
        }
        out.addAll(open.values());
        out.sort(Comparator.comparingInt((Rect<K> r) -> r.z0()).thenComparingInt(Rect::x0));
        return out;
    }
}
