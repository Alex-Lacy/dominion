package io.github.alexlacy.dominion.compat;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.InfoPages;
import io.github.alexlacy.dominion.mobs.TokenMobRegistry;
import io.github.alexlacy.dominion.scarcity.GrowthRules;
import java.util.List;
import java.util.Map;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * JEI info pages (only loaded when JEI is installed): what Dominion's items do, which biomes home-only
 * items, crops and animals belong to, and where each token mob lives. Text comes from {@link InfoPages}.
 */
@JeiPlugin
public final class DominionJeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath(Dominion.MODID, "info");
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        Map<String, List<String>> pages = InfoPages.build(GrowthRules.scarcity(), TokenMobRegistry.TABLE);
        pages.forEach((id, lines) -> {
            var item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
            if (item == Items.AIR) return;
            registration.addItemStackInfo(new ItemStack(item), lines.stream().map(Component::literal).toArray(Component[]::new));
        });
    }
}
