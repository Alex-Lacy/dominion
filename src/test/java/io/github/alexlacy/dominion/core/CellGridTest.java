package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CellGridTest {
    @Test
    void defaultWorldUsesFourteenChunkCells() {
        // Default world from the audit: 37 land regions of 768 blocks plus a 300-block coastal strip.
        double land = 38 * 768.0 * 768.0;
        double coast = 1.6 * 2 * Math.sqrt(Math.PI * land);
        CellGrid grid = CellGrid.forWorld(land + coast * 300, 6, 100, 2, 24);
        assertEquals(14, grid.cellChunks());
        assertEquals(224, grid.cellBlocks());
    }

    @Test
    void negativeCoordinatesFloor() {
        CellGrid grid = new CellGrid(14);
        assertEquals(new CellPos(-1, -1), grid.cellOfBlock(-1, -1));
        assertEquals(new CellPos(0, 0), grid.cellOfBlock(223, 0));
        assertEquals(new CellPos(1, 0), grid.cellOfBlock(224, 0));
        assertEquals(new CellPos(-1, 0), grid.cellOfChunk(-14, 13));
    }
}
