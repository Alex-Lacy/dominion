package io.github.alexlacy.dominion.core;

/**
 * The claim settings a world gets once, when it's created: cell size, how many cells can be claimed, the
 * players it was sized for, the founding gap, and the base price P0. Mirrors the audit's layout().
 *
 * @param cellChunks       cell side in chunks
 * @param claimableCells   cells that count toward the fair share (land, and sea within reach of the coast)
 * @param players          players the world was made for
 * @param foundingGapCells a Founding Stone's centre must be more than this many cells from any claim
 */
public record ClaimLayout(int cellChunks, int claimableCells, int players, int foundingGapCells) {
    public static final int TARGET_CELLS_PER_FAIR_SHARE = 100;
    public static final int MIN_CELL_CHUNKS = 2, MAX_CELL_CHUNKS = 24;
    /** Coastal sea reach is 300 blocks at region size 768, scaled with the region size. */
    public static final double SEA_REACH_PER_REGION_BLOCK = 300.0 / 768.0;
    /**
     * Founding gap: 40% of the side of a fair share of cells (about 4 cells, 900 blocks in the audit's reference
     * world). Tied to land per player, so the same number of players fits at any world size.
     */
    public static final double FOUNDING_GAP_SHARE = 0.4;

    public ClaimLayout {
        if (cellChunks < 1 || claimableCells < 1 || players < 1 || foundingGapCells < 0) {
            throw new IllegalArgumentException("bad claim layout " + cellChunks + " " + claimableCells + " " + players + " " + foundingGapCells);
        }
    }

    public int cellBlocks() {
        return cellChunks * 16;
    }

    public CellGrid grid() {
        return new CellGrid(cellChunks);
    }

    /** F: claimable cells per player. */
    public double fairShare() {
        return claimableCells / (double) players;
    }

    public static double seaReach(int regionSizeBlocks) {
        return regionSizeBlocks * SEA_REACH_PER_REGION_BLOCK;
    }

    public static int cellChunksFor(double claimableArea, int players) {
        return CellGrid.forWorld(claimableArea, players, TARGET_CELLS_PER_FAIR_SHARE, MIN_CELL_CHUNKS, MAX_CELL_CHUNKS).cellChunks();
    }

    public static int foundingGapCells(double fairShare) {
        return (int) Math.ceil(FOUNDING_GAP_SHARE * Math.sqrt(fairShare));
    }

    /** The audit's estimate for an idealised continent: regions x region size squared, with a blobby coast. */
    public static ClaimLayout estimate(int landRegions, int regionSizeBlocks, int players) {
        double land = (double) landRegions * regionSizeBlocks * regionSizeBlocks;
        double coast = 1.6 * 2 * Math.sqrt(Math.PI * land);
        double claimable = land + coast * seaReach(regionSizeBlocks);
        int chunks = cellChunksFor(claimable, players);
        int cells = (int) Math.floor(claimable / ((double) chunks * 16 * chunks * 16));
        return new ClaimLayout(chunks, cells, players, foundingGapCells(cells / (double) players));
    }

    /** Text form saved with the world: "cellChunks claimableCells players foundingGapCells". */
    public String format() {
        return cellChunks + " " + claimableCells + " " + players + " " + foundingGapCells;
    }

    public static ClaimLayout parse(String s) {
        String[] f = s.strip().split("\\s+");
        return new ClaimLayout(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]));
    }
}
