package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.CellPos;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A Land Deed: made with /claim deed (and a sheet of paper) for one cell of your land. Hand it, sell it or
 * trade it like any item; whoever holds it and uses it takes the cell, if the cell still belongs to the
 * one who wrote it. The cell needn't touch the new owner's land. Deeds are how land is bought, sold and
 * swapped, and they can be stolen: a carried deed always drops when you die, even with keepInventory.
 */
public final class DeedItem extends Item {
    public DeedItem(Properties properties) {
        super(properties);
    }

    /** A deed for cell, written by seller. */
    public static ItemStack create(ServerPlayer seller, CellPos cell) {
        ItemStack stack = new ItemStack(ClaimEvents.DEED.get());
        CompoundTag tag = new CompoundTag();
        tag.putInt("cell_x", cell.x());
        tag.putInt("cell_z", cell.z());
        tag.putString("seller", seller.getUUID().toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Land Deed: " + describe(cell)));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Signed over by " + seller.getName().getString()),
                Component.literal("Whoever uses it takes this cell. Drops on death."))));
        return stack;
    }

    static String describe(CellPos cell) {
        var s = Claims.session();
        int b = s == null ? 0 : s.layout().cellBlocks();
        return "cell at " + (cell.x() * b + b / 2) + ", " + (cell.z() * b + b / 2);
    }

    static @Nullable CellPos cell(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return null;
        CompoundTag t = d.copyTag();
        if (t.getStringOr("seller", "").isEmpty()) return null;
        return new CellPos(t.getIntOr("cell_x", 0), t.getIntOr("cell_z", 0));
    }

    static @Nullable UUID seller(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return null;
        try {
            return UUID.fromString(d.copyTag().getStringOr("seller", ""));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        ItemStack stack = p.getItemInHand(hand);
        String msg = redeem(p, stack);
        p.sendSystemMessage(Component.literal(msg).withStyle(msg.startsWith(TAKEN) ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
        if (msg.startsWith(TAKEN)) {
            stack.shrink(1);
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.FAIL;
    }

    static final String TAKEN = "The cell is yours";

    /** Takes the deed's cell for p, or says why not. Starts with "The cell is yours" on success. */
    public static String redeem(ServerPlayer p, ItemStack stack) {
        var s = Claims.session();
        if (s == null) return "Deeds only work in a Dominion world.";
        CellPos cell = cell(stack);
        UUID seller = seller(stack);
        if (cell == null || seller == null) return "This deed is blank. Write one with /claim deed while standing in your land.";
        UUID owner = s.state().map().owner(cell).orElse(null);
        if (p.getUUID().equals(seller)) return "This deed for the " + describe(cell) + " is yours to give: hand it to the new owner.";
        if (!seller.equals(owner)) return "This deed is void: " + Claims.nameOf(seller) + " no longer holds that cell.";
        if (s.state().map().cellsOf(seller).size() <= 1) return "That's " + Claims.nameOf(seller) + "'s last cell; it can't be signed away.";
        s.state().map().forceClaim(p.getUUID(), cell);
        s.state().setDirty();
        io.github.alexlacy.dominion.log.PlaytestLog.claim(p, "deed from " + Claims.nameOf(seller), cell.x(), cell.z(), s.state().map().cellsOf(p.getUUID()).size(), 0, "deed");
        var server = p.level().getServer();
        ServerPlayer from = server == null ? null : server.getPlayerList().getPlayer(seller);
        if (from != null) from.sendSystemMessage(Component.literal(p.getName().getString() + " used your deed and now holds the " + describe(cell) + ".").withStyle(net.minecraft.ChatFormatting.YELLOW));
        return TAKEN + ": " + Claims.nameOf(seller) + "'s deed for the " + describe(cell) + " is redeemed.";
    }

    static boolean touches(io.github.alexlacy.dominion.core.ClaimMap map, UUID player, CellPos cell) {
        int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] o : d) {
            if (player.equals(map.owner(new CellPos(cell.x() + o[0], cell.z() + o[1])).orElse(null))) return true;
        }
        return false;
    }

    /** keepInventory or not, deeds a player carries fall where they die, for anyone to pick up. */
    public static int dropDeeds(ServerPlayer p) {
        int n = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(ClaimEvents.DEED.get())) continue;
            inv.setItem(i, ItemStack.EMPTY);
            var drop = new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY() + 0.5, p.getZ(), st);
            drop.setPickUpDelay(10);
            p.level().addFreshEntity(drop);
            n += st.getCount();
        }
        return n;
    }

    static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof net.minecraft.server.level.ServerLevel sl)) return;
        // Without keepInventory the deed drops with everything else; with it, only deeds drop.
        if (sl.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) {
            if (dropDeeds(p) > 0) p.sendSystemMessage(Component.literal("Your land deeds fell where you died.").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }
}
