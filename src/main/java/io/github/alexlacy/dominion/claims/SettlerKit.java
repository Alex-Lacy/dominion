package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.Scarcity;
import io.github.alexlacy.dominion.planner.HomeLocator;
import io.github.alexlacy.dominion.scarcity.GrowthRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What a new territory starts with, so no start is a dead end (a desert or ice start has no trees to make a
 * crafting table from): a crafting table, a claim table, wooden tools, sticks, bread, seed for a crop that grows here and a pair
 * of animals that breed here. Same size for everyone; what's in it follows the land.
 */
public final class SettlerKit {
    /** Plantables per crop, in the order tried. */
    private static final Map<String, String[]> SEED = new LinkedHashMap<>();
    /** Animals tried in order; chickens first because their eggs keep the flock going. */
    private static final String[] ANIMALS = {"minecraft:chicken", "minecraft:sheep", "minecraft:cow", "minecraft:pig", "minecraft:rabbit"};

    static {
        SEED.put("minecraft:wheat", new String[] {"minecraft:wheat_seeds", "12"});
        SEED.put("minecraft:potato", new String[] {"minecraft:potato", "6"});
        SEED.put("minecraft:carrot", new String[] {"minecraft:carrot", "6"});
        SEED.put("minecraft:beetroot", new String[] {"minecraft:beetroot_seeds", "12"});
        SEED.put("minecraft:melon", new String[] {"minecraft:melon_seeds", "6"});
        SEED.put("minecraft:sweet_berries", new String[] {"minecraft:sweet_berries", "6"});
        SEED.put("minecraft:glow_berries", new String[] {"minecraft:glow_berries", "6"});
    }

    private SettlerKit() {}

    /** The kit for a territory founded at x, z. */
    public static List<ItemStack> forPlace(HomeLocator loc, double x, double z) {
        List<ItemStack> kit = new ArrayList<>();
        kit.add(new ItemStack(Items.CRAFTING_TABLE));
        kit.add(new ItemStack(ClaimEvents.CLAIM_TABLE_ITEM.get()));
        kit.add(new ItemStack(Items.WOODEN_PICKAXE));
        kit.add(new ItemStack(Items.WOODEN_AXE));
        kit.add(new ItemStack(Items.STICK, 16));
        kit.add(new ItemStack(Items.BREAD, 12));
        Scarcity s = GrowthRules.scarcity();
        for (var e : SEED.entrySet()) {
            if (loc.isHome(s.crops().get(e.getKey()), x, z)) {
                kit.add(new ItemStack(Claims.item(e.getValue()[0]), Integer.parseInt(e.getValue()[1])));
                break;
            }
        }
        for (String animal : ANIMALS) {
            if (loc.isHome(s.breedHomes(animal), x, z)) {
                Item egg = Claims.item(animal + "_spawn_egg");
                if (egg != Items.AIR) kit.add(new ItemStack(egg, 2));
                break;
            }
        }
        return kit;
    }

    public static String describe(List<ItemStack> kit) {
        StringBuilder sb = new StringBuilder();
        for (ItemStack st : kit) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(st.getCount()).append(' ').append(st.getHoverName().getString());
        }
        return sb.toString();
    }

    /** Gives the kit; what doesn't fit drops at the player's feet. */
    public static void give(ServerPlayer p, List<ItemStack> kit) {
        for (ItemStack st : kit) {
            ItemStack copy = st.copy();
            if (!p.getInventory().add(copy) && !copy.isEmpty()) {
                p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), copy));
            }
        }
    }
}
