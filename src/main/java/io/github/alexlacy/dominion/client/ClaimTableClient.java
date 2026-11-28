package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.claims.ClaimMapPayload;
import net.minecraft.client.Minecraft;

/** Client-only: opens the claim table screen when the server sends a map. */
public final class ClaimTableClient {
    private ClaimTableClient() {}

    public static void open(ClaimMapPayload map) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ClaimTableScreen open) open.update(map);
        else mc.setScreenAndShow(new ClaimTableScreen(map));
    }
}
