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

    /** A fuel entry: these stacks burn this many ticks and cook this many items. */
    private record Fuel(List<ItemStack> inputs, int burnTime, float smeltCount) implements mezz.jei.api.recipe.vanilla.IJeiFuelingRecipe {
        @Override
        public List<ItemStack> getInputs() {
            return inputs;
        }

        @Override
        public int getBurnTime() {
            return burnTime;
        }

        @Override
        public float getSmeltCount() {
            return smeltCount;
        }
    }

    /**
     * JEI works fuel out on the client, which never sees Dominion's burn times (they're server data): it showed coal
     * cooking 8 and charcoal not at all. Its coal, charcoal and coal block entries are swapped for the real ones
     * (see {@link io.github.alexlacy.dominion.fuel.Fuels}); a blast furnace or smoker burns fuel twice as fast and
     * cooks twice as fast, so the item counts are the same in all three.
     */
    @Override
    public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime runtime) {
        var manager = runtime.getRecipeManager();
        java.util.Set<net.minecraft.world.item.Item> ours = java.util.Set.of(Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK);
        var types = List.of(mezz.jei.api.constants.RecipeTypes.SMELTING_FUEL, mezz.jei.api.constants.RecipeTypes.BLASTING_FUEL,
                mezz.jei.api.constants.RecipeTypes.SMOKING_FUEL);
        for (int i = 0; i < types.size(); i++) {
            var type = types.get(i);
            int div = i == 0 ? 1 : 2;
            try {
                List<mezz.jei.api.recipe.vanilla.IJeiFuelingRecipe> old = manager.createRecipeLookup(type).get()
                        .filter(r -> r.getInputs().stream().anyMatch(st -> ours.contains(st.getItem()))).toList();
                List<mezz.jei.api.recipe.vanilla.IJeiFuelingRecipe> added = new java.util.ArrayList<>();
                // Anything else that shared an entry with coal keeps its own burn time.
                for (var r : old) {
                    List<ItemStack> rest = r.getInputs().stream().filter(st -> !ours.contains(st.getItem())).toList();
                    if (!rest.isEmpty()) added.add(new Fuel(rest, r.getBurnTime(), r.getSmeltCount()));
                }
                added.add(new Fuel(List.of(new ItemStack(Items.COAL)), io.github.alexlacy.dominion.fuel.Fuels.COAL_TICKS / div, io.github.alexlacy.dominion.fuel.Fuels.COAL_TICKS / 200f));
                added.add(new Fuel(List.of(new ItemStack(Items.CHARCOAL)), io.github.alexlacy.dominion.fuel.Fuels.CHARCOAL_TICKS / div, io.github.alexlacy.dominion.fuel.Fuels.CHARCOAL_TICKS / 200f));
                added.add(new Fuel(List.of(new ItemStack(Items.COAL_BLOCK)), io.github.alexlacy.dominion.fuel.Fuels.COAL_BLOCK_TICKS / div, io.github.alexlacy.dominion.fuel.Fuels.COAL_BLOCK_TICKS / 200f));
                manager.hideRecipes(type, old);
                manager.addRecipes(type, added);
            } catch (RuntimeException e) {
                Dominion.LOGGER.warn("Dominion: couldn't correct JEI's fuel entries for {}", type, e);
            }
        }
    }
}
