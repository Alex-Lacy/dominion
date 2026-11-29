package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.CellPos;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

/**
 * Villagers as population. Villagers living in one of your cells take a little off the price of the cells next to
 * it (the 8 around, corners included): villagerDiscount percent each, up to villagerDiscountCap; housed villagers
 * (a bed and a workstation claimed) add the same again, up to a further villagerHousedDiscountCap. Counted every
 * 30 seconds over the loaded overworld; a village keeps its count while its chunks are unloaded.
 */
public final class Villagers {
    private Villagers() {}

    /** Per cell: {villagers, housed villagers}. */
    private static final Map<CellPos, int[]> BY_CELL = new HashMap<>();
    /** Villagers seen per chunk at its last scan, by cell, so unloaded villages keep counting. */
    private static final Map<Long, Map<CellPos, int[]>> BY_CHUNK = new HashMap<>();

    public static void clear() {
        BY_CELL.clear();
        BY_CHUNK.clear();
    }

    /** {villagers, housed} in the player's cells around this cell (the 8 neighbours). */
    public static int[] around(UUID player, CellPos cell) {
        int[] n = new int[2];
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                CellPos c = new CellPos(cell.x() + dx, cell.z() + dz);
                int[] v = BY_CELL.get(c);
                if (v == null || !player.equals(Claims.owner(c))) continue;
                n[0] += v[0];
                n[1] += v[1];
            }
        }
        return n;
    }

    /** The share (0..1) villagers next to this cell take off the player's price for it. */
    public static double off(UUID player, CellPos cell) {
        int[] n = around(player, cell);
        return off(n[0], n[1]);
    }

    static double off(int villagers, int housed) {
        double per = DominionConfig.VILLAGER_DISCOUNT.getAsInt() / 100.0;
        double cap = DominionConfig.VILLAGER_DISCOUNT_MAX.getAsInt() / 100.0;
        double housedCap = DominionConfig.VILLAGER_HOUSED_DISCOUNT_MAX.getAsInt() / 100.0;
        return Math.min(cap, per * villagers) + Math.min(housedCap, per * housed);
    }

    /** The price multiplier for this player and cell: 1.0 with no villagers next to it. */
    public static double factor(UUID player, CellPos cell) {
        return Math.max(0.0, 1.0 - off(player, cell));
    }

    static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    public static void scan(ServerLevel level) {
        scan(level, level.getEntities(EntityTypes.VILLAGER, e -> e.isAlive()));
    }

    /** A villager with both a bed (home) and a workstation (job site) claimed. */
    public static boolean housed(net.minecraft.world.entity.Entity e) {
        return e instanceof net.minecraft.world.entity.LivingEntity v
                && v.getBrain().getMemory(MemoryModuleType.HOME).isPresent()
                && v.getBrain().getMemory(MemoryModuleType.JOB_SITE).isPresent();
    }

    /** Counts these villagers (the smoke test passes its own, since its test chunks may not be ticking yet). */
    public static void scan(ServerLevel level, Iterable<? extends net.minecraft.world.entity.Entity> villagers) {
        Map<Long, Map<CellPos, int[]>> seen = new HashMap<>();
        for (var v : villagers) {
            CellPos cell = Claims.cellAt(v.blockPosition());
            if (Claims.owner(cell) == null) continue;
            int[] n = seen.computeIfAbsent(key(v.getBlockX() >> 4, v.getBlockZ() >> 4), k -> new HashMap<>()).computeIfAbsent(cell, k -> new int[2]);
            n[0]++;
            if (housed(v)) n[1]++;
        }
        // Chunks loaded now replace their old count; unloaded chunks keep theirs.
        BY_CHUNK.keySet().removeIf(k -> level.hasChunk((int) (k >> 32), (int) (long) k) && !seen.containsKey(k));
        BY_CHUNK.putAll(seen);
        BY_CELL.clear();
        for (var m : BY_CHUNK.values()) {
            m.forEach((c, n) -> {
                int[] t = BY_CELL.computeIfAbsent(c, k -> new int[2]);
                t[0] += n[0];
                t[1] += n[1];
            });
        }
    }
}
