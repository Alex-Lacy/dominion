package io.github.alexlacy.dominion;

import io.github.alexlacy.dominion.claims.ClaimEvents;
import io.github.alexlacy.dominion.mobs.TokenMobRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The Dominion creative tab. It lists every item the mod registers, read from the registers themselves,
 * so a new item can't be left out; the smoke test checks the registry against {@link #items()} too.
 */
public final class DominionTab {
    private DominionTab() {}

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Dominion.MODID);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("dominion", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.dominion"))
            .icon(() -> new ItemStack(ClaimEvents.FOUNDING_STONE.get()))
            .displayItems((params, out) -> items().forEach(out::accept))
            .build());

    /** Every Dominion item: the claim items first, then Pale Hide and Sounding Boots, then one spawn egg per biome token mob. */
    public static List<Item> items() {
        List<Item> all = new ArrayList<>();
        ClaimEvents.ITEMS.getEntries().forEach(h -> all.add(h.get()));
        io.github.alexlacy.dominion.mobs.keepers.SoundingBoots.ITEMS.getEntries().forEach(h -> all.add(h.get()));
        io.github.alexlacy.dominion.diet.ComboFoods.ITEMS.getEntries().forEach(h -> all.add(h.get()));
        TokenMobRegistry.EGGS.getEntries().forEach(h -> all.add(h.get()));
        return all;
    }

    public static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
