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
    /** Owner name to player, as of the last snapshot, and what each player was last sent (treaties change it too). */
    private static Map<String, UUID> owners = Map.of();
    private static final Map<UUID, Integer> SENT = new java.util.HashMap<>();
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
        // Each player's copy also says whose land they hold a treaty for, so it can change when the claims haven't.
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, now, false);
        if (fp == lastFingerprint) return;
        lastFingerprint = fp;
        for (var l : SERVER_LISTENERS) {
            try {
                l.accept(now);
            } catch (RuntimeException e) {
                io.github.alexlacy.dominion.Dominion.LOGGER.warn("Dominion: a map integration failed to update", e);
            }
        }
    }

    public static void onLogin(ServerPlayer p) {
        if (Claims.session() != null) send(p, snapshot(), true);
    }

    public static void clear() {
        lastFingerprint = 0;
        SENT.clear();
    }

    private static void send(ServerPlayer p, TerritoryPayload t, boolean always) {
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer) return;
        var s = Claims.session();
        int range = s == null || s.state().hidesOutline(p.getUUID()) ? 0 : io.github.alexlacy.dominion.DominionConfig.OUTLINE_RANGE.getAsInt();
        UUID me = p.getUUID();
        String name = "";
        List<String> allies = new ArrayList<>();
        for (var e : owners.entrySet()) {
            if (e.getValue().equals(me)) name = e.getKey();
            else if (Treaties.tier(e.getValue(), me) != io.github.alexlacy.dominion.core.Treaty.Tier.NONE) allies.add(e.getKey());
        }
        TerritoryPayload mine = t.forViewer(range, name, allies);
        Integer was = SENT.put(me, mine.hashCode());
        if (always || was == null || was != mine.hashCode()) PacketDistributor.sendToPlayer(p, mine);
    }

    public static TerritoryPayload snapshot() {
        var s = Claims.session();
        if (s == null) return new TerritoryPayload(16, List.of());
        Map<CellPos, UUID> all = s.state().map().all();
        List<TerritoryPayload.Area> areas = new ArrayList<>();
        Map<String, UUID> names = new java.util.LinkedHashMap<>();
        for (var r : CellRects.of(all)) {
            String name = Claims.nameOf(r.owner());
            names.put(name, r.owner());
            areas.add(new TerritoryPayload.Area(name, PlayerColours.rgb(s.state().colour(r.owner())),
                    r.x0(), r.z0(), r.x1(), r.z1()));
        }
        owners = names;
        // Cells with a siege camp set against them: everyone sees those marked.
        List<Long> sieged = new ArrayList<>();
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            for (var camp : io.github.alexlacy.dominion.siege.Sieges.camps(server)) sieged.add(TerritoryPayload.cell(camp.target().x(), camp.target().z()));
            java.util.Collections.sort(sieged);
        }
        return new TerritoryPayload(s.layout().cellBlocks(), List.copyOf(areas)).withSieged(sieged);
    }
}
