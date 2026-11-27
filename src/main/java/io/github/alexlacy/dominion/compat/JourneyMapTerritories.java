package io.github.alexlacy.dominion.compat;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.claims.TerritoryPayload;
import io.github.alexlacy.dominion.client.ClientTerritories;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.model.MapPolygon;
import journeymap.api.v2.client.model.ShapeProperties;
import journeymap.api.v2.common.JourneyMapPlugin;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * JourneyMap plugin (found by JourneyMap itself; never loaded without it): fills each territory on the minimap
 * and full map in its owner's colour, with a solid edge.
 */
@JourneyMapPlugin(apiVersion = IClientAPI.API_VERSION)
public final class JourneyMapTerritories implements IClientPlugin {
    private IClientAPI api;

    @Override
    public String getModId() {
        return Dominion.MODID;
    }

    @Override
    public void initialize(IClientAPI api) {
        this.api = api;
        ClientTerritories.listen(this::redraw);
    }

    private void redraw(TerritoryPayload t) {
        if (api == null) return;
        api.removeAll(Dominion.MODID);
        int cb = t.cellBlocks();
        int i = 0;
        for (TerritoryPayload.Area a : t.areas()) {
            int x0 = a.x0() * cb, z0 = a.z0() * cb, x1 = (a.x1() + 1) * cb, z1 = (a.z1() + 1) * cb;
            MapPolygon poly = new MapPolygon(new BlockPos(x0, 64, z0), new BlockPos(x0, 64, z1), new BlockPos(x1, 64, z1), new BlockPos(x1, 64, z0));
            ShapeProperties shape = new ShapeProperties().setFillColor(a.rgb()).setFillOpacity(0.3f)
                    .setStrokeColor(a.rgb()).setStrokeOpacity(0.0f).setStrokeWidth(0f);
            PolygonOverlay overlay = new PolygonOverlay(Dominion.MODID, Level.OVERWORLD, shape, poly);
            overlay.setOverlayGroupName("Territories").setTitle(a.owner() + "'s land").setLabel("");
            try {
                api.show(overlay);
            } catch (Exception e) {
                Dominion.LOGGER.warn("Dominion: JourneyMap refused a territory overlay", e);
                return;
            }
            i++;
        }
    }
}
