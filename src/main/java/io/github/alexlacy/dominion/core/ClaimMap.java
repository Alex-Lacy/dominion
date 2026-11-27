package io.github.alexlacy.dominion.core;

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

    /** Extra claims owned beyond the free 3x3 founding block: the n in the price formula. */
    public int extraClaims(UUID player) {
        return Math.max(0, cellsOf(player).size() - 9);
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
     * May the player found an outpost (a second start) centred here? They must already have land; none of the
     * 3x3 may be claimed; it must be minGapCells from anyone else's land, like a first founding, and away from
     * their own (an outpost touching your land would just be nine ordinary claims).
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

    /** Founds an outpost: the 3x3 around centre, if checkOutpost allows it. */
    public Result foundOutpost(UUID player, CellPos centre, int minGapCells) {
        Result r = checkOutpost(player, centre, minGapCells);
        if (r != Result.OK) return r;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) put(new CellPos(centre.x() + dx, centre.z() + dz), player);
        }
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
    }

    /** Removes every cell the player owns. */
    public void releaseAll(UUID player) {
        Set<CellPos> mine = byOwner.remove(player);
        if (mine != null) {
            mine.forEach(owners::remove);
        }
    }

    private void put(CellPos cell, UUID player) {
        owners.put(cell, player);
        byOwner.computeIfAbsent(player, k -> new HashSet<>()).add(cell);
    }
}
