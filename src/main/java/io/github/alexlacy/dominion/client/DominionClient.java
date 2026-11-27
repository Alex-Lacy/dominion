package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent;

/** Client-only: the Customize button for the Dominion world type. */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class DominionClient {
    private DominionClient() {}

    @SubscribeEvent
    public static void presetEditors(RegisterPresetEditorsEvent event) {
        event.register(ResourceKey.create(Registries.WORLD_PRESET, Identifier.fromNamespaceAndPath(Dominion.MODID, "supercontinent")),
                DominionWorldScreen::new);
    }
}
