package io.github.alexlacy.dominion.core;

/**
 * Fixed square claim cells, sized once at world creation so an equal share is about
 * {@code targetCellsPerFairShare} cells whatever the map size.
 *
 * <pre>cell side (chunks) = clamp(round(sqrt(claimableArea / (players * target)) / 16), min, max)</pre>
 */
public record CellGrid(int cellChunks) {
    public CellGrid {
        if (cellChunks < 1) {
            throw new IllegalArgumentException("cellChunks must be >= 1");
        }
    }

    public static CellGrid forWorld(double claimableAreaBlocks, int expectedPlayers, int targetCellsPerFairShare, int minChunks, int maxChunks) {
        double sideBlocks = Math.sqrt(claimableAreaBlocks / ((double) expectedPlayers * targetCellsPerFairShare));
        long chunks = Math.round(sideBlocks / 16.0);
        return new CellGrid((int) Math.min(maxChunks, Math.max(minChunks, chunks)));
    }

    public int cellBlocks() {
        return cellChunks * 16;
    }

    public CellPos cellOfBlock(int blockX, int blockZ) {
        int size = cellBlocks();
        return new CellPos(Math.floorDiv(blockX, size), Math.floorDiv(blockZ, size));
    }

    public CellPos cellOfChunk(int chunkX, int chunkZ) {
        return new CellPos(Math.floorDiv(chunkX, cellChunks), Math.floorDiv(chunkZ, cellChunks));
    }
}
