package io.github.alexlacy.dominion.log;

import io.github.alexlacy.dominion.Dominion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Lag watchdog: when ticks run slow (over 45 ms on average), logs the chunks with the most entities, what
 * they mostly are and whose land they're in, to the server log and dominion-logs/lag.csv, at most once a
 * minute. /dominion lag shows the same list on demand.
 */
public final class LagWatch {
    static final double SLOW_MS = 45;
    private static final int CHECK_EVERY = 20 * 10;
    private static final long REPORT_GAP_MS = 60_000;
    private static long lastReport;

    private LagWatch() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener(LagWatch::onTick);
    }

    /** One crowded chunk. */
    public record Hotspot(int chunkX, int chunkZ, int entities, String mostly, int mostlyCount, String owner) {
        public String describe() {
            return String.format("chunk %d, %d (blocks %d, %d; %s): %d entities, mostly %d %s", chunkX, chunkZ, chunkX * 16 + 8, chunkZ * 16 + 8,
                    owner, entities, mostlyCount, mostly);
        }
    }

    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_EVERY != 0) return;
        double mspt = server.getAverageTickTimeNanos() / 1e6;
        long now = System.currentTimeMillis();
        if (mspt < SLOW_MS || now - lastReport < REPORT_GAP_MS) return;
        lastReport = now;
        List<Hotspot> top = hotspots(server.overworld(), 5);
        Dominion.LOGGER.warn("Dominion lag: {} ms a tick with {} players. Busiest chunks: {}", String.format("%.1f", mspt), server.getPlayerCount(),
                String.join("; ", top.stream().map(Hotspot::describe).toList()));
        if (!io.github.alexlacy.dominion.DominionConfig.PLAYTEST_LOGS.getAsBoolean()) return;
        for (var h : top) {
            PlaytestLog.write("lag.csv", "time,mspt,players,chunk_x,chunk_z,entities,mostly,mostly_count,owner",
                    PlaytestLog.csv(PlaytestLog.now(), String.format("%.1f", mspt), server.getPlayerCount(), h.chunkX(), h.chunkZ(),
                            h.entities(), h.mostly(), h.mostlyCount(), h.owner()));
        }
    }

    /** The n chunks with the most entities in the level, busiest first. */
    public static List<Hotspot> hotspots(ServerLevel level, int n) {
        Map<Long, Map<String, Integer>> byChunk = new HashMap<>();
        for (Entity e : level.getAllEntities()) {
            if (e == null || e.isRemoved()) continue;
            long key = ((long) (e.getBlockX() >> 4) << 32) ^ ((e.getBlockZ() >> 4) & 0xFFFFFFFFL);
            String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
            byChunk.computeIfAbsent(key, k -> new HashMap<>()).merge(type, 1, Integer::sum);
        }
        List<Hotspot> out = new ArrayList<>();
        for (var e : byChunk.entrySet()) {
            int cx = (int) (e.getKey() >> 32), cz = e.getKey().intValue();
            int total = e.getValue().values().stream().mapToInt(Integer::intValue).sum();
            var most = e.getValue().entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
            var pos = new net.minecraft.core.BlockPos(cx * 16 + 8, 64, cz * 16 + 8);
            var owner = io.github.alexlacy.dominion.Territory.ownerAt(pos);
            String who = owner.isPresent() ? io.github.alexlacy.dominion.claims.Claims.nameOf(owner.get()) + "'s land" : "wilderness";
            out.add(new Hotspot(cx, cz, total, most.getKey(), most.getValue(), who));
        }
        out.sort((a, b) -> Integer.compare(b.entities(), a.entities()));
        return out.subList(0, Math.min(n, out.size()));
    }
}
