package io.github.alexlacy.dominion.client;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.diet.FoodGroups;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client-only: a food's groups in its tooltip ("Food group: Grain, Sweets"), for nutritional variety. */
@EventBusSubscriber(modid = Dominion.MODID, value = Dist.CLIENT)
public final class DietTooltip {
    private DietTooltip() {}

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var groups = FoodGroups.of(event.getItemStack());
        if (groups == null) return;
        String label = groups.size() > 1 ? "Food groups: " : "Food group: ";
        event.getToolTip().add(Component.literal(label + FoodGroups.describe(groups)).withStyle(groups.isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.GREEN));
    }
}
