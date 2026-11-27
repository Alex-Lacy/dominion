package io.github.alexlacy.dominion.log;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.DominionConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Playtest logs, as CSV in the world folder's dominion-logs, so a test weekend feeds straight back into
 * the design audit with no one taking notes: claims.csv (every founding and paid claim), handovers.csv
 * (every item one player picks up that another player dropped) and tps.csv (every 10 minutes).
 */
public final class PlaytestLog {
    private PlaytestLog() {}

    private static volatile @Nullable Path dir;
    private static final int TPS_EVERY = 20 * 60 * 10;

    public static void register(IEventBus gameBus) {
        gameBus.addListener((ServerStartedEvent e) -> dir = e.getServer().getWorldPath(LevelResource.ROOT).resolve("dominion-logs"));
        gameBus.addListener((ServerStoppedEvent e) -> dir = null);
        gameBus.addListener(PlaytestLog::onPickup);
        gameBus.addListener(PlaytestLog::onTick);
    }

    public static @Nullable Path dir() {
        return dir;
    }

    /** A founding or paid claim. kind: found or claim. */
    public static void claim(Player player, String kind, int cellX, int cellZ, int claimNumber, double vp, String items) {
        write("claims.csv", "time,player,uuid,kind,cell_x,cell_z,claim_number,vp,items",
                csv(now(), player.getName().getString(), player.getUUID().toString(), kind, cellX, cellZ, claimNumber, String.format("%.2f", vp), items));
    }

    static void onPickup(ItemEntityPickupEvent.Post event) {
        Player taker = event.getPlayer();
        if (!(event.getItemEntity().getOwner() instanceof Player giver) || giver.getUUID().equals(taker.getUUID())) return;
        var stack = event.getOriginalStack();
        int taken = stack.getCount() - event.getCurrentStack().getCount();
        if (taken <= 0) return;
        var pos = taker.blockPosition();
        write("handovers.csv", "time,from,to,item,count,x,y,z",
                csv(now(), giver.getName().getString(), taker.getName().getString(),
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), taken, pos.getX(), pos.getY(), pos.getZ()));
    }

    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % TPS_EVERY != 0) return;
        double mspt = server.getAverageTickTimeNanos() / 1e6;
        write("tps.csv", "time,players,mspt,tps", csv(now(), server.getPlayerCount(), String.format("%.1f", mspt), String.format("%.1f", Math.min(20, 1000 / Math.max(1e-3, mspt)))));
    }

    private static String now() {
        return Instant.now().toString();
    }

    private static String csv(Object... cells) {
        StringBuilder sb = new StringBuilder();
        for (Object c : cells) {
            String s = String.valueOf(c);
            if (s.contains(",") || s.contains("\"")) s = '"' + s.replace("\"", "\"\"") + '"';
            sb.append(sb.isEmpty() ? "" : ",").append(s);
        }
        return sb.toString();
    }

    private static synchronized void write(String file, String header, String line) {
        Path d = dir;
        if (d == null || !DominionConfig.PLAYTEST_LOGS.getAsBoolean()) return;
        try {
            Files.createDirectories(d);
            Path f = d.resolve(file);
            String text = (Files.exists(f) ? "" : header + "\n") + line + "\n";
            Files.writeString(f, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            Dominion.LOGGER.warn("Could not write playtest log {}", file, e);
        }
    }
}
