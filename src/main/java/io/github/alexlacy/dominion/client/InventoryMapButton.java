package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.claims.ClaimActionPayload;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** A "Map" button on the survival inventory, in Dominion worlds: opens the claims map where you stand. */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class InventoryMapButton {
    private InventoryMapButton() {}

    private static Button button;

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof InventoryScreen inv) || !ClientTerritories.inDominion()) return;
        button = Button.builder(Component.literal("Map"), b -> ClientPacketDistributor.sendToServer(
                        new ClaimActionPayload(ClaimActionPayload.OPEN_MAP, 0, 0)))
                .bounds(inv.getLeftPos() + inv.getImageWidth() - 34, inv.getTopPos() - 22, 34, 20)
                .tooltip(Tooltip.create(Component.literal("Claims map: whose land is where, prices, what grows. Same as /claim map.")))
                .build();
        event.addListener(button);
    }

    /** The recipe book slides the inventory sideways: keep the button over its corner. */
    @SubscribeEvent
    public static void render(ScreenEvent.Render.Pre event) {
        if (button != null && event.getScreen() instanceof InventoryScreen inv) {
            button.setPosition(inv.getLeftPos() + inv.getImageWidth() - 34, inv.getTopPos() - 22);
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientTerritories.reset();
        button = null;
    }
}
