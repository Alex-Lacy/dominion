package io.github.alexlacy.dominion.planner;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimLayout;
import io.github.alexlacy.dominion.core.Economy;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Measures a planned world for claiming: land and coastal sea on a 16-block grid, the cell size that gives
 * about 100 cells per player, which cells count, and what each cell holds (biomes, coast). Pure Java.
 */
public final class ClaimSurvey {
    private static final int STEP = 16;

    /** What a cell holds: biome sample counts (land only), land share, and whether it touches the coast. */
    public record CellInfo(Map<String, Integer> biomes, double landShare, boolean coastal, boolean claimable) {
        public String mainBiome() {
            return biomes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("minecraft:ocean");
        }
    }

    private final ContinentPlan plan;
    private final ClaimLayout layout;
    private final int half, size;
    private final boolean[] land, claimable;
    private final Map<CellPos, CellInfo> cells = new HashMap<>();
    private final java.util.List<Strongholds.Site> strongholds;

    private ClaimSurvey(ContinentPlan plan, int players, ClaimLayout fixed) {
        this.plan = plan;
        this.strongholds = Strongholds.sites(plan, players);
        this.half = (int) Math.ceil(plan.borderSide() / 2 / STEP);
        this.size = 2 * half + 1;
        this.land = new boolean[size * size];
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                land[i * size + j] = !plan.biomeAt(x(i), x(j)).contains("ocean");
            }
        }
        // Sea within reach of land counts too (8-neighbour steps on the grid).
        int reach = (int) Math.round(ClaimLayout.seaReach(plan.config().regionSizeBlocks()) / STEP);
        int[] dist = new int[size * size];
        java.util.Arrays.fill(dist, Integer.MAX_VALUE);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int k = 0; k < land.length; k++) {
            if (land[k]) {
                dist[k] = 0;
                queue.add(k);
            }
        }
        while (!queue.isEmpty()) {
            int k = queue.poll(), i = k / size, j = k % size;
            if (dist[k] >= reach) continue;
            for (int di = -1; di <= 1; di++) {
                for (int dj = -1; dj <= 1; dj++) {
                    int a = i + di, b = j + dj;
                    if (a < 0 || b < 0 || a >= size || b >= size) continue;
                    int nk = a * size + b;
                    if (dist[nk] > dist[k] + 1) {
                        dist[nk] = dist[k] + 1;
                        queue.add(nk);
                    }
                }
            }
        }
        this.claimable = new boolean[size * size];
        long claimableSamples = 0;
        for (int k = 0; k < dist.length; k++) {
            claimable[k] = dist[k] <= reach;
            if (claimable[k]) claimableSamples++;
        }
        if (fixed != null) {
            this.layout = fixed;
        } else {
            double area = claimableSamples * (double) STEP * STEP;
            int chunks = ClaimLayout.cellChunksFor(area, players);
            int count = countClaimableCells(chunks);
            this.layout = new ClaimLayout(chunks, Math.max(1, count), players,
                    ClaimLayout.foundingGapCells(Math.max(1, count) / (double) players));
        }
    }

    /** Surveys a new world and picks its layout. */
    public static ClaimSurvey create(ContinentPlan plan, int players) {
        return new ClaimSurvey(plan, players, null);
    }

    /** Re-surveys a world whose layout was saved when it was created. */
    public static ClaimSurvey withLayout(ContinentPlan plan, ClaimLayout layout) {
        return new ClaimSurvey(plan, layout.players(), layout);
    }

    public ClaimLayout layout() {
        return layout;
    }

    public ContinentPlan plan() {
        return plan;
    }

    private int x(int i) {
        return (i - half) * STEP + STEP / 2;
    }

    private int index(int block) {
        return Math.floorDiv(block, STEP) + half;
    }

    private int countClaimableCells(int chunks) {
        int cellBlocks = chunks * 16;
        int r = (int) Math.ceil(half * STEP / (double) cellBlocks) + 1;
        int count = 0;
        for (int cx = -r; cx <= r; cx++) {
            for (int cz = -r; cz <= r; cz++) {
                if (claimableShare(cx, cz, cellBlocks) >= 0.5) count++;
            }
        }
        return count;
    }

    /** The stronghold sites. Their land can be claimed; the shaft to the portal room stays open to all in game. */
    public java.util.List<Strongholds.Site> strongholds() {
        return strongholds;
    }

    private double claimableShare(int cx, int cz, int cellBlocks) {
        int n = 0, yes = 0;
        for (int bx = cx * cellBlocks; bx < (cx + 1) * cellBlocks; bx += STEP) {
            for (int bz = cz * cellBlocks; bz < (cz + 1) * cellBlocks; bz += STEP) {
                int i = index(bx), j = index(bz);
                n++;
                if (i >= 0 && j >= 0 && i < size && j < size && claimable[i * size + j]) yes++;
            }
        }
        return n == 0 ? 0 : yes / (double) n;
    }

    /** A cell beyond the world border: open sea that can't be claimed. */
    private static final CellInfo OUTSIDE = new CellInfo(Map.of(), 0, false, false);

    /**
     * What a cell holds. Cached, for cells that touch the surveyed world; anything further out is open sea and
     * isn't kept, so cell numbers from a client (a map pan, a pay request) can't grow the cache without limit.
     */
    public CellInfo cell(CellPos cell) {
        long cb = layout.cellBlocks(), edge = (long) (half + 1) * STEP;
        if (cell.x() * cb > edge || (cell.x() + 1) * cb < -edge || cell.z() * cb > edge || (cell.z() + 1) * cb < -edge) return OUTSIDE;
        return cells.computeIfAbsent(cell, this::measureCell);
    }

    private CellInfo measureCell(CellPos cell) {
        int cb = layout.cellBlocks();
        Map<String, Integer> mix = new LinkedHashMap<>();
        int n = 0, landN = 0;
        int step = Math.max(8, cb / 8);
        for (int bx = cell.x() * cb + step / 2; bx < (cell.x() + 1) * cb; bx += step) {
            for (int bz = cell.z() * cb + step / 2; bz < (cell.z() + 1) * cb; bz += step) {
                n++;
                String b = plan.biomeAt(bx, bz);
                if (!b.contains("ocean")) {
                    landN++;
                    mix.merge(b, 1, Integer::sum);
                }
            }
        }
        double share = n == 0 ? 0 : landN / (double) n;
        return new CellInfo(mix, share, share > 0 && share < 1, claimableShare(cell.x(), cell.z(), cb) >= 0.5);
    }

    /** Cell value M before clamping: the cell's biome weight (plus 0.15 on the coast) over the world's average. */
    public double cellValue(CellPos cell, Economy economy) {
        return rawValue(cell(cell), economy) / averageValue(economy);
    }

    private static double rawValue(CellInfo info, Economy economy) {
        int total = info.biomes().values().stream().mapToInt(Integer::intValue).sum();
        double w = total == 0 ? 1.0 : info.biomes().entrySet().stream()
                .mapToDouble(e -> economy.weight(e.getKey()) * e.getValue()).sum() / total;
        return w + (info.coastal() ? 0.15 : 0);
    }

    private double average = Double.NaN;

    private double averageValue(Economy economy) {
        if (Double.isNaN(average)) {
            // Land samples' biome weights, averaged: what an average cell is worth.
            double sum = 0;
            int n = 0;
            for (int i = 0; i < size; i += 2) {
                for (int j = 0; j < size; j += 2) {
                    if (land[i * size + j]) {
                        sum += economy.weight(plan.biomeAt(x(i), x(j)));
                        n++;
                    }
                }
            }
            average = n == 0 ? 1 : sum / n;
        }
        return average;
    }
}
