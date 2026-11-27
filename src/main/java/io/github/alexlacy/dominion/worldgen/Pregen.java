package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.PregenArea;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * /dominion pregen: generates the whole continent and a margin of sea in the background, nearest the centre
 * first, so the first session doesn't stutter. It goes slower while players are online and picks up where it
 * left off after a restart (progress is kept in the world's data folder).
 */
public final class Pregen {
    /** Chunks being generated at once: a few while people play, more on an empty server. */
    private static final int BUSY = 3, IDLE = 12;
    private static final int REPORT_TICKS = 20 * 30;
    private static final int SAVE_TICKS = 20 * 60;
    static final int MARGIN_CHUNKS = 6;

    private static int[] chunks;
    private static int next;
    private static boolean running;
    private static long startedAt;
    private static int startedFrom;
    /** Who started it, to send them progress now and then. */
    private static java.util.UUID asker;
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
    private static final AtomicInteger DONE = new AtomicInteger();
    private static final AtomicInteger FAILED = new AtomicInteger();

    private Pregen() {}

    public static void register(IEventBus gameBus) {
        gameBus.addListener((ServerStartedEvent e) -> resume(e.getServer()));
        gameBus.addListener((ServerStoppingEvent e) -> {
            if (running) save(e.getServer());
            running = false;
            chunks = null;
        });
        gameBus.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    /** Starts, or carries on from the saved point. Returns a line for the person who asked. */
    public static String start(MinecraftServer server, @org.jspecify.annotations.Nullable java.util.UUID who) {
        asker = who;
        ContinentPlan plan = ActivePlan.get();
        if (plan == null) return "Pre-generation only works in a Dominion world.";
        if (running) return status();
        chunks = PregenArea.chunks(plan, MARGIN_CHUNKS);
        next = Math.min(readSaved(server), total());
        if (next >= total()) {
            next = 0;
        }
        begin(server);
        return "Pre-generating " + total() + " chunks (the continent and " + MARGIN_CHUNKS * 16 + " blocks of sea around it)"
                + (next > 0 ? ", carrying on from " + next : "") + ". /dominion pregen status shows progress; /dominion pregen stop pauses it.";
    }

    public static String stop(MinecraftServer server) {
        if (!running) return "Pre-generation isn't running.";
        running = false;
        save(server);
        return "Pre-generation paused at " + next + " of " + total() + " chunks. /dominion pregen carries on.";
    }

    public static String status() {
        if (chunks == null) return "Pre-generation isn't running. /dominion pregen starts it.";
        int done = Math.min(next, total());
        String eta = "";
        long secs = (System.currentTimeMillis() - startedAt) / 1000;
        int since = done - startedFrom;
        if (running && since > 20 && secs > 0) {
            long left = (long) ((total() - done) * (secs / (double) since));
            eta = ", about " + (left >= 3600 ? (left / 3600) + " h " + (left % 3600) / 60 + " min" : Math.max(1, left / 60) + " min") + " left";
        }
        return String.format("Pre-generation %s: %d of %d chunks (%d%%)%s%s.", running ? "running" : (done >= total() ? "finished" : "paused"),
                done, total(), total() == 0 ? 100 : 100 * done / total(), eta, FAILED.get() > 0 ? ", " + FAILED.get() + " failed" : "");
    }

    public static boolean running() {
        return running;
    }

    /** For the smoke test: generate just the first n chunks and report how many came out. */
    static int[] area() {
        ContinentPlan plan = ActivePlan.get();
        return plan == null ? new int[0] : PregenArea.chunks(plan, MARGIN_CHUNKS);
    }

    private static int total() {
        return chunks == null ? 0 : chunks.length / 2;
    }

    private static void begin(MinecraftServer server) {
        running = true;
        startedAt = System.currentTimeMillis();
        startedFrom = next;
        FAILED.set(0);
        save(server);
        Dominion.LOGGER.info("Dominion: {}", status());
    }

    private static void resume(MinecraftServer server) {
        if (ActivePlan.get() == null) return;
        Path file = file(server);
        if (!Files.exists(file)) return;
        try {
            String[] s = Files.readString(file).trim().split("\\s+");
            if (s.length >= 2 && s[0].equals("running")) {
                chunks = PregenArea.chunks(ActivePlan.get(), MARGIN_CHUNKS);
                next = Math.min(Integer.parseInt(s[1]), total());
                if (next < total()) begin(server);
            }
        } catch (IOException | RuntimeException e) {
            Dominion.LOGGER.warn("Dominion: couldn't read pre-generation progress", e);
        }
    }

    private static void tick(MinecraftServer server) {
        if (!running || chunks == null) return;
        ServerLevel level = server.overworld();
        int limit = server.getPlayerCount() > 0 ? BUSY : IDLE;
        // Don't pile on when the server is already behind (more than 40 ms a tick on average).
        if (server.getAverageTickTimeNanos() > 40_000_000L) limit = 1;
        while (IN_FLIGHT.get() < limit && next < total()) {
            int cx = chunks[2 * next], cz = chunks[2 * next + 1];
            next++;
            IN_FLIGHT.incrementAndGet();
            try {
                level.getChunkSource().getChunkFuture(cx, cz, ChunkStatus.FULL, true).whenComplete((r, err) -> {
                    IN_FLIGHT.decrementAndGet();
                    if (err != null || r == null || !r.isSuccess()) FAILED.incrementAndGet();
                    else DONE.incrementAndGet();
                });
            } catch (RuntimeException e) {
                IN_FLIGHT.decrementAndGet();
                FAILED.incrementAndGet();
            }
        }
        int t = server.getTickCount();
        if (t % SAVE_TICKS == 0) save(server);
        if (t % REPORT_TICKS == 0 || (next >= total() && IN_FLIGHT.get() == 0)) {
            String line = status();
            if (next >= total() && IN_FLIGHT.get() == 0) {
                running = false;
                save(server);
                line = "Pre-generation finished: " + total() + " chunks" + (FAILED.get() > 0 ? " (" + FAILED.get() + " failed)" : "") + ".";
                Dominion.LOGGER.info("Dominion: {}", line);
            }
            Component msg = Component.literal(line).withColor(0xA0A0A0);
            var who = asker == null ? null : server.getPlayerList().getPlayer(asker);
            if (who != null) who.sendSystemMessage(msg);
            if (running) Dominion.LOGGER.info("Dominion: {}", line);
        }
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.DATA).resolve("dominion_pregen.txt");
    }

    private static int readSaved(MinecraftServer server) {
        try {
            Path f = file(server);
            if (!Files.exists(f)) return 0;
            String[] s = Files.readString(f).trim().split("\\s+");
            return s.length >= 2 ? Integer.parseInt(s[1]) : 0;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    private static void save(MinecraftServer server) {
        try {
            Path f = file(server);
            Files.createDirectories(f.getParent());
            // Step back over chunks still in flight, so a crash re-does them rather than skipping them.
            int safe = Math.max(0, next - IN_FLIGHT.get());
            Files.writeString(f, (running ? "running " : "paused ") + safe + "\n");
        } catch (IOException e) {
            Dominion.LOGGER.warn("Dominion: couldn't save pre-generation progress", e);
        }
    }
}
