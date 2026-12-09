package io.github.alexlacy.dominion.fuel;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

/**
 * Coal is the better fuel. Burn times are data: coal (12 items) and coal blocks (108) are set by overriding vanilla's
 * cooking/time_coal and time_coal_block; charcoal shares time_coal in vanilla, so it's pointed at its own,
 * dominion:cooking/time_charcoal (6 items).
 */
public final class Fuels {
    private Fuels() {}

    /** Burn times in a furnace (a blast furnace or smoker burns them in half the time, cooking as many items). */
    public static final int COAL_TICKS = 12 * 200, CHARCOAL_TICKS = 6 * 200, COAL_BLOCK_TICKS = 108 * 200;

    public static final ResourceKey<ContextIntProvider> CHARCOAL_TIME =
            ResourceKey.create(Registries.CONTEXT_INT_PROVIDER, Identifier.fromNamespaceAndPath(Dominion.MODID, "cooking/time_charcoal"));

    /**
     * NeoForge ships its own minecraft:torch recipe (sticks by tag, coal or charcoal), which loads over a mod's. The
     * coal-only one is in a built-in pack that always loads on top, so charcoal only makes Dominion's 2 torches.
     */
    public static void addPacks(net.neoforged.neoforge.event.AddPackFindersEvent event) {
        if (event.getPackType() != net.minecraft.server.packs.PackType.SERVER_DATA) return;
        event.addPackFinders(Identifier.fromNamespaceAndPath(Dominion.MODID, "datapacks/torch_recipes"), net.minecraft.server.packs.PackType.SERVER_DATA,
                net.minecraft.network.chat.Component.literal("Dominion torch recipes"), net.minecraft.server.packs.repository.PackSource.BUILT_IN, true,
                net.minecraft.server.packs.repository.Pack.Position.TOP);
    }

    public static void modifyComponents(ModifyDefaultComponentsEvent event) {
        event.modify(Items.CHARCOAL, (builder, lookup, item) ->
                builder.set(DataComponents.COOKING_FUEL, new CookingFuel(CHARCOAL_TIME, ContextFloatProviders.COOKING_DEFAULT_SPEED_MULTIPLIER)));
    }
}
