package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.claims.TerritoryPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Client-only: the latest territories from the server, for minimap integrations. */
public final class ClientTerritories {
    private static TerritoryPayload latest = new TerritoryPayload(16, List.of());
    private static final List<Consumer<TerritoryPayload>> LISTENERS = new ArrayList<>();

    private ClientTerritories() {}

    public static TerritoryPayload latest() {
        return latest;
    }

    public static void listen(Consumer<TerritoryPayload> l) {
        LISTENERS.add(l);
        l.accept(latest);
    }

    public static void update(TerritoryPayload t) {
        latest = t;
        for (var l : LISTENERS) {
            try {
                l.accept(t);
            } catch (RuntimeException e) {
                io.github.alexlacy.dominion.Dominion.LOGGER.warn("Dominion: minimap overlay failed to update", e);
            }
        }
    }
}
