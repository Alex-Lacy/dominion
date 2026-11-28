package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.Dominion;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Client-only entry point: the mod list's Config button opens NeoForge's screen for Dominion's settings. */
@Mod(value = Dominion.MODID, dist = Dist.CLIENT)
public final class DominionClientMod {
    public DominionClientMod(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
