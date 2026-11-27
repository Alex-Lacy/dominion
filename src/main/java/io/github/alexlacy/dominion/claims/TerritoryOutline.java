package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.PlayerColours;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Says "Entering AL's land" when a player crosses a border. The outline itself is drawn on each client
 * (client/BorderRenderer) from the territories TerritorySync sends.
 */
public final class TerritoryOutline {
    static final int PERIOD = 10;
    private static final Map<UUID, Optional<UUID>> LAST_OWNER = new HashMap<>();

    private TerritoryOutline() {}

    public static void tick(MinecraftServer server) {
        var s = Claims.session();
        if (s == null || server.getTickCount() % PERIOD != 0) return;
        ServerLevel level = server.overworld();
        ClaimMap map = s.state().map();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != level) {
                LAST_OWNER.remove(p.getUUID());
                continue;
            }
            borderMessage(p, map);
        }
    }

    public static void clear() {
        LAST_OWNER.clear();
    }

    private static void borderMessage(ServerPlayer p, ClaimMap map) {
        Optional<UUID> now = map.owner(Claims.cellAt(p.blockPosition()));
        Optional<UUID> before = LAST_OWNER.put(p.getUUID(), now);
        if (before == null || before.equals(now) || !DominionConfig.BORDER_MESSAGES.getAsBoolean()) return;
        Component msg;
        if (now.isPresent()) {
            UUID o = now.get();
            String text = o.equals(p.getUUID()) ? "Entering your land" : "Entering " + Claims.nameOf(o) + "'s land";
            msg = Component.literal(text).withColor(colour(o));
        } else {
            UUID o = before.get();
            String text = o.equals(p.getUUID()) ? "Leaving your land: wilderness" : "Leaving " + Claims.nameOf(o) + "'s land: wilderness";
            msg = Component.literal(text).withColor(0xC0C0C0);
        }
        p.sendOverlayMessage(msg);
    }

    static int colour(UUID owner) {
        var s = Claims.session();
        return s == null ? 0xFFFFFF : PlayerColours.rgb(s.state().colour(owner));
    }

    /** For the CI check: how many blocks of border the player's client would draw from here. */
    public static int motesFor(ServerPlayer p) {
        var s = Claims.session();
        if (s == null) return 0;
        ClaimMap map = s.state().map();
        return io.github.alexlacy.dominion.core.BorderEdges.near(c -> map.owner(c).orElse(null), s.layout().cellBlocks(),
                p.getBlockX(), p.getBlockZ(), DominionConfig.OUTLINE_RANGE.getAsInt()).size();
    }
}
