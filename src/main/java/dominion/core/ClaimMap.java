package dominion.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Who owns which cell. Pure Java so the rules are unit-tested; the Minecraft side wraps it in SavedData.
 * Rules: founding claims a 3x3 block of cells away from other claims; every later claim must touch
 * the owner's land by an edge.
 */
public final class ClaimMap {
    public enum Result { OK, ALREADY_CLAIMED, NOT_CONTIGUOUS, TOO_CLOSE, ALREADY_FOUNDED, NOT_FOUNDED, NOT_CLAIMABLE, OWN_LAND }

    private final Map<CellPos, UUID> owners = new HashMap<>();
    private final Map<UUID, Set<CellPos>> byOwner = new HashMap<>();

    public Optional<UUID> owner(CellPos cell) {
        return Optional.ofNullable(owners.get(cell));
    }

    public Set<CellPos> cellsOf(UUID player) {
        return Set.copyOf(byOwner.getOrDefault(player, Set.of()));
    }

    /** Cells each player has bought at a claims table, ever (a sale or a lost siege doesn't lower it). */
    private final Map<UUID, Integer> bought = new HashMap<>();

    /**
     * The n in the price formula: cells held beyond the free 3x3 founding block, or cells ever bought, whichever
     * is more. Counting purchases stops deed shuttling: handing deeds to a friend, buying cheap, then taking
     * them back. A player who receives deeds pays more for their next cell, as before.
     */
    public int extraClaims(UUID player) {
        return Math.max(Math.max(0, count(player) - 9), bought(player));
    }

    /** Cells the player has bought at a claims table. */
    public int bought(UUID player) {
        return bought.getOrDefault(player, 0);
    }

    /**
     * Records a purchase, after the cell is claimed. A world saved before purchases were counted starts from
     * the cells held beyond the founding block.
     */
    public void recordPurchase(UUID player) {
        bought.put(player, Math.max(bought(player) + 1, count(player) - 9));
    }

    /** Sets the purchase count (loading a save). */
    public void setBought(UUID player, int n) {
        if (n > 0) bought.put(player, n); else bought.remove(player);
    }

    /** Every player's purchase count (saving). */
    public Map<UUID, Integer> boughtCounts() {
        return java.util.Collections.unmodifiableMap(bought);
    }

    /** How many cells the player owns. */
    public int count(UUID player) {
        Set<CellPos> mine = byOwner.get(player);
        return mine == null ? 0 : mine.size();
    }

    /** Places a Founding Stone: claims the centre cell and its 8 neighbours. minGapCells is measured to any other claim. */
    public Result found(UUID player, CellPos centre, int minGapCells) {
        if (byOwner.containsKey(player) && !byOwner.get(player).isEmpty()) {
            return Result.ALREADY_FOUNDED;
        }
        for (var e : owners.entrySet()) {
            if (e.getKey().chebyshevDistance(centre) <= minGapCells) {
                return Result.TOO_CLOSE;
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                put(new CellPos(centre.x() + dx, centre.z() + dz), player);
            }
        }
        return Result.OK;
    }

    /**
     * May the player found an outpost (a second start, one cell) here? They must already have land; it must be
     * minGapCells from anyone else's land, like a first founding, and away from their own (an outpost next to your
     * land would just be an ordinary claim).
     */
    public Result checkOutpost(UUID player, CellPos centre, int minGapCells) {
        Set<CellPos> mine = byOwner.get(player);
        if (mine == null || mine.isEmpty()) return Result.NOT_FOUNDED;
        for (var e : owners.entrySet()) {
            long d = e.getKey().chebyshevDistance(centre);
            if (e.getValue().equals(player)) {
                if (d <= 2) return Result.OWN_LAND;
            } else if (d <= minGapCells) {
                return Result.TOO_CLOSE;
            }
        }
        return Result.OK;
    }

    /** Founds an outpost: the single cell centre, if checkOutpost allows it. */
    public Result foundOutpost(UUID player, CellPos centre, int minGapCells) {
        Result r = checkOutpost(player, centre, minGapCells);
        if (r != Result.OK) return r;
        put(centre, player);
        return Result.OK;
    }

    public Result check(UUID player, CellPos cell) {
        if (owners.containsKey(cell)) {
            return Result.ALREADY_CLAIMED;
        }
        Set<CellPos> mine = byOwner.get(player);
        if (mine == null || mine.isEmpty()) {
            return Result.NOT_FOUNDED;
        }
        for (CellPos n : cell.edgeNeighbours()) {
            if (mine.contains(n)) {
                return Result.OK;
            }
        }
        return Result.NOT_CONTIGUOUS;
    }

    public Result claim(UUID player, CellPos cell) {
        Result r = check(player, cell);
        if (r == Result.OK) {
            put(cell, player);
        }
        return r;
    }

    /** How a new cell sits against the player's land, for the price's shape multiplier. */
    public enum Shape { PLAIN, INFILL, FINGER }

    /**
     * Infill: 3 or more of the 4 edge neighbours are the player's. Finger: of the 8 cells around it (corners
     * included) only one is the player's, so it sticks out as a one-cell-wide spur. Growing off the 3x3 founding
     * block or along a broad edge always touches two or more, so only long thin spurs pay it.
     */
    public Shape shape(UUID player, CellPos cell) {
        if (isInfill(player, cell)) return Shape.INFILL;
        Set<CellPos> mine = byOwner.getOrDefault(player, Set.of());
        int around = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && mine.contains(new CellPos(cell.x() + dx, cell.z() + dz))) around++;
            }
        }
        return around == 1 ? Shape.FINGER : Shape.PLAIN;
    }

    /** Infill: 3 or more of the 4 edge neighbours already belong to the player. */
    public boolean isInfill(UUID player, CellPos cell) {
        Set<CellPos> mine = byOwner.getOrDefault(player, Set.of());
        int n = 0;
        for (CellPos c : cell.edgeNeighbours()) {
            if (mine.contains(c)) {
                n++;
            }
        }
        return n >= 3;
    }

    /**
     * Told of every cell whose owner changes (claimed, taken, freed), after the change. The game side splits chest
     * pairs left astride the new border. Static, so maps made for tests tell it too.
     */
    public static volatile java.util.function.Consumer<CellPos> ownerChanged = c -> {};

    /** Claims a cell with no rules checked. For tests and admin commands only. */
    public void forceClaim(UUID player, CellPos cell) {
        UUID old = owners.get(cell);
        if (old != null) {
            byOwner.getOrDefault(old, new HashSet<>()).remove(cell);
        }
        put(cell, player);
    }

    /** Every claimed cell and its owner. */
    public Map<CellPos, UUID> all() {
        return java.util.Collections.unmodifiableMap(owners);
    }

    /** Frees one cell. For tests and admin commands only. */
    public void release(CellPos cell) {
        UUID old = owners.remove(cell);
        if (old != null && byOwner.containsKey(old)) byOwner.get(old).remove(cell);
        if (old != null) ownerChanged.accept(cell);
    }

    /** Removes every cell the player owns. */
    public void releaseAll(UUID player) {
        Set<CellPos> mine = byOwner.remove(player);
        if (mine != null) {
            mine.forEach(owners::remove);
            mine.forEach(ownerChanged);
        }
    }

    private void put(CellPos cell, UUID player) {
        UUID old = owners.put(cell, player);
        byOwner.computeIfAbsent(player, k -> new HashSet<>()).add(cell);
        if (!player.equals(old)) ownerChanged.accept(cell);
    }
}
