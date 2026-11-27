package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

class BorderEdgesTest {
    private static final int CB = 32;

    @Test
    void middleOfALargeTerritoryHasNoEdges() {
        assertTrue(BorderEdges.near(c -> "A", CB, 16, 16, 12).isEmpty());
    }

    @Test
    void lonelyCellShowsAllFourSidesInsideTheCell() {
        var edges = BorderEdges.near(c -> c.equals(new CellPos(0, 0)) ? "A" : null, CB, 16, 16, 40);
        assertEquals(4 * CB, edges.size());
        for (var e : edges) {
            assertTrue(e.blockX() >= 0 && e.blockX() < CB && e.blockZ() >= 0 && e.blockZ() < CB, e.toString());
        }
    }

    @Test
    void neighboursEachGetTheirOwnSide() {
        Map<CellPos, String> owners = Map.of(new CellPos(0, 0), "A", new CellPos(1, 0), "B");
        var edges = BorderEdges.near(owners::get, CB, CB, 16, 4);
        var onShared = edges.stream().filter(e -> e.axis() == 0 && e.line() == CB).toList();
        assertTrue(onShared.stream().anyMatch(e -> e.owner().equals("A") && e.blockX() == CB - 1));
        assertTrue(onShared.stream().anyMatch(e -> e.owner().equals("B") && e.blockX() == CB));
    }

    @Test
    void rangeLimitsTheEdges() {
        var edges = BorderEdges.near(c -> c.equals(new CellPos(0, 0)) ? "A" : null, CB, -10, 16, 12);
        assertFalse(edges.isEmpty());
        for (var e : edges) {
            double dx = (e.axis() == 0 ? e.line() : e.along()) - (-10), dz = (e.axis() == 0 ? e.along() : e.line()) - 16;
            assertTrue(dx * dx + dz * dz <= 144, e.toString());
        }
    }
}
