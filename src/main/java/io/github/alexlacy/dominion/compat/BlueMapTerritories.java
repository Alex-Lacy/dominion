package io.github.alexlacy.dominion.compat;

import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.math.Shape;
import io.github.alexlacy.dominion.claims.TerritoryPayload;
import io.github.alexlacy.dominion.claims.TerritorySync;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * BlueMap web map (server side, only loaded when BlueMap is installed): a "Territories" layer with each
 * player's land filled in their colour.
 */
public final class BlueMapTerritories {
    private static final String SET_ID = "dominion-territories";
    private static volatile TerritoryPayload latest;

    private BlueMapTerritories() {}

    public static void register() {
        TerritorySync.listen(t -> {
            latest = t;
            BlueMapAPI.getInstance().ifPresent(BlueMapTerritories::apply);
        });
        BlueMapAPI.onEnable(BlueMapTerritories::apply);
    }

    private static void apply(BlueMapAPI api) {
        TerritoryPayload t = latest;
        if (t == null) t = TerritorySync.snapshot();
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        MarkerSet set = new MarkerSet("Territories", true, false);
        int cb = t.cellBlocks(), i = 0;
        for (TerritoryPayload.Area a : t.areas()) {
            double x0 = a.x0() * cb, z0 = a.z0() * cb, x1 = (a.x1() + 1) * cb, z1 = (a.z1() + 1) * cb;
            int rgb = a.rgb();
            ShapeMarker m = ShapeMarker.builder()
                    .label(a.owner() + "'s land")
                    .shape(Shape.createRect(x0, z0, x1, z1), 64)
                    .fillColor(new Color((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff, 0.3f))
                    .lineColor(new Color((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff, 0.0f))
                    .lineWidth(0)
                    .depthTestEnabled(false)
                    .build();
            set.put("t" + i++, m);
        }
        api.getWorld(server.overworld()).ifPresent(world -> {
            for (var map : world.getMaps()) map.getMarkerSets().put(SET_ID, set);
        });
    }
}
