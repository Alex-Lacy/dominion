package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The territory border pieces near a point, one per block of border, for drawing outlines. Each owned side
 * of a border gets its own piece, so where two territories meet both colours show.
 */
public final class BorderEdges {
    private BorderEdges() {}

    /**
     * One block of border. The border runs along x = line (axis 0) or z = line (axis 1), covering the block
     * from {@code along} to {@code along + 1} on the other axis. {@code inside} is +1 when the owner's land is
     * on the high side of the line, -1 when it's on the low side.
     */
    public record Edge(int axis, int line, int along, int inside, Object owner) {
        /** The block column just inside the owner's land, as x, z. */
        public int blockX() {
            return axis == 0 ? (inside > 0 ? line : line - 1) : along;
        }

        public int blockZ() {
            return axis == 0 ? along : (inside > 0 ? line : line - 1);
        }
    }

    /** Edges within {@code range} blocks of px, pz. ownerOf gives a cell's owner (any key), or null for wilderness. */
    public static <K> List<Edge> near(Function<CellPos, K> ownerOf, int cellBlocks, int px, int pz, int range) {
        List<Edge> out = new ArrayList<>();
        if (range <= 0 || cellBlocks <= 0) return out;
        long r2 = (long) range * range;
        for (int axis = 0; axis < 2; axis++) {
            int pa = axis == 0 ? px : pz, pb = axis == 0 ? pz : px;
            for (int k = Math.floorDiv(pa - range, cellBlocks) + 1; (long) k * cellBlocks <= pa + range; k++) {
                int line = k * cellBlocks;
                for (int b = pb - range; b <= pb + range; b++) {
                    long da = line - pa, db = b - pb;
                    if (da * da + db * db > r2) continue;
                    int cellB = Math.floorDiv(b, cellBlocks);
                    CellPos lo = axis == 0 ? new CellPos(k - 1, cellB) : new CellPos(cellB, k - 1);
                    CellPos hi = axis == 0 ? new CellPos(k, cellB) : new CellPos(cellB, k);
                    K a = ownerOf.apply(lo), c = ownerOf.apply(hi);
                    if (Objects.equals(a, c)) continue;
                    if (a != null) out.add(new Edge(axis, line, b, -1, a));
                    if (c != null) out.add(new Edge(axis, line, b, +1, c));
                }
            }
        }
        return out;
    }
}
