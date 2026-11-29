package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.planner.HomeLocator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What a new territory starts with, so no start is a dead end (a desert or ice start has no trees to make a
 * crafting table from): a crafting table, a claim table, wooden tools, bread and a dowsing rod. The same for everyone; food
 * that lasts comes from the land (every region has a crop or animal at home there) or from trade.
 */
public final class SettlerKit {
    private SettlerKit() {}

    /** The kit for a territory founded at x, z (the same everywhere for now; the place is kept for later tuning). */
    public static List<ItemStack> forPlace(HomeLocator loc, double x, double z) {
        List<ItemStack> kit = new ArrayList<>();
        kit.add(new ItemStack(Items.CRAFTING_TABLE));
        kit.add(new ItemStack(ClaimEvents.CLAIM_TABLE_ITEM.get()));
        kit.add(new ItemStack(Items.WOODEN_PICKAXE));
        kit.add(new ItemStack(Items.WOODEN_AXE));
        kit.add(new ItemStack(Items.BREAD, 12));
        kit.add(new ItemStack(ClaimEvents.DOWSING_ROD.get()));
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
