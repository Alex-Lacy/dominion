package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.DominionConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;

/**
 * Villagers as population: each villager living in your land takes villagerDiscount percent off your claim
 * prices, up to villagerDiscountMax. Counted every 30 seconds over the loaded overworld, so a village is only
 * counted while someone is near it (the count is kept between scans, not reset when the chunks unload).
 */
public final class Villagers {
    private Villagers() {}

    private static final Map<UUID, Integer> COUNT = new HashMap<>();
    /** Villagers seen per chunk at its last scan, so unloaded villages keep counting. */
    private static final Map<Long, Map<UUID, Integer>> BY_CHUNK = new HashMap<>();

    public static void clear() {
        COUNT.clear();
        BY_CHUNK.clear();
    }

    public static int count(UUID player) {
        return COUNT.getOrDefault(player, 0);
    }

    /** The price multiplier for a player: 1.0 with no villagers. */
    public static double factor(UUID player) {
        double per = DominionConfig.VILLAGER_DISCOUNT.getAsInt() / 100.0, max = DominionConfig.VILLAGER_DISCOUNT_MAX.getAsInt() / 100.0;
        return 1.0 - Math.min(max, per * count(player));
    }

    static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    public static void scan(ServerLevel level) {
        scan(level, level.getEntities(EntityTypes.VILLAGER, e -> e.isAlive()));
    }

    /** Counts these villagers (the smoke test passes its own, since its test chunks may not be ticking yet). */
    public static void scan(ServerLevel level, Iterable<? extends net.minecraft.world.entity.Entity> villagers) {
        Map<Long, Map<UUID, Integer>> seen = new HashMap<>();
        for (var v : villagers) {
            UUID owner = Claims.owner(Claims.cellAt(v.blockPosition()));
            if (owner == null) continue;
            seen.computeIfAbsent(key(v.getBlockX() >> 4, v.getBlockZ() >> 4), k -> new HashMap<>()).merge(owner, 1, Integer::sum);
        }
        // Chunks loaded now replace their old count; unloaded chunks keep theirs.
        BY_CHUNK.keySet().removeIf(k -> level.hasChunk((int) (k >> 32), (int) (long) k) && !seen.containsKey(k));
        BY_CHUNK.putAll(seen);
        COUNT.clear();
        for (var m : BY_CHUNK.values()) m.forEach((u, n) -> COUNT.merge(u, n, Integer::sum));
    }
}
