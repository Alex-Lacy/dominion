package io.github.alexlacy.dominion.core;

import java.util.List;

/** A claim cell coordinate. Adjacency is by edge only, never by corner. */
public record CellPos(int x, int z) {
    public List<CellPos> edgeNeighbours() {
        return List.of(new CellPos(x + 1, z), new CellPos(x - 1, z), new CellPos(x, z + 1), new CellPos(x, z - 1));
    }

    public long chebyshevDistance(CellPos o) {
        return Math.max(Math.abs((long) x - o.x), Math.abs((long) z - o.z));
    }
}
