package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.CellRects;
import io.github.alexlacy.dominion.core.PlayerColours;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Keeps maps up to date: every few seconds, if any claim, colour or name changed, sends every player the
 * territories (for the JourneyMap overlay) and tells server-side map mods (BlueMap).
 */
public final class TerritorySync {
    private static final int PERIOD = 100;
    private static int lastFingerprint;
    private static final List<Consumer<TerritoryPayload>> SERVER_LISTENERS = new ArrayList<>();

    private TerritorySync() {}

    /** A server-side map integration that wants every new set of territories. */
    public static void listen(Consumer<TerritoryPayload> listener) {
        SERVER_LISTENERS.add(listener);
    }

    public static void tick(MinecraftServer server) {
        if (Claims.session() == null || server.getTickCount() % PERIOD != 0) return;
        TerritoryPayload now = snapshot();
        int fp = now.hashCode();
        if (fp == lastFingerprint) return;
        lastFingerprint = fp;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, now);
        for (var l : SERVER_LISTENERS) {
            try {
                l.accept(now);
            } catch (RuntimeException e) {
                io.github.alexlacy.dominion.Dominion.LOGGER.warn("Dominion: a map integration failed to update", e);
            }
        }
    }

    public static void onLogin(ServerPlayer p) {
        if (Claims.session() != null) send(p, snapshot());
    }

    public static void clear() {
        lastFingerprint = 0;
    }

    private static void send(ServerPlayer p, TerritoryPayload t) {
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer) return;
        var s = Claims.session();
        int range = s == null || s.state().hidesOutline(p.getUUID()) ? 0 : io.github.alexlacy.dominion.DominionConfig.OUTLINE_RANGE.getAsInt();
        PacketDistributor.sendToPlayer(p, t.withOutlineRange(range));
    }

    public static TerritoryPayload snapshot() {
        var s = Claims.session();
        if (s == null) return new TerritoryPayload(16, List.of());
        Map<CellPos, UUID> all = s.state().map().all();
        List<TerritoryPayload.Area> areas = new ArrayList<>();
        for (var r : CellRects.of(all)) {
            areas.add(new TerritoryPayload.Area(Claims.nameOf(r.owner()), PlayerColours.rgb(s.state().colour(r.owner())),
                    r.x0(), r.z0(), r.x1(), r.z1()));
        }
        return new TerritoryPayload(s.layout().cellBlocks(), List.copyOf(areas));
    }
}
