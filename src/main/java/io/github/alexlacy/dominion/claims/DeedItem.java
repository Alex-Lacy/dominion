package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.CellPos;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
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
 * A Land Deed is the ownership of one bought cell. Buying a cell makes its deed. Whoever right-clicks with it
 * becomes the cell's owner, so deeds are bought, sold, traded and stolen like any item. If the deed is
 * destroyed (burnt, despawned, lost in the void), its cell goes back to the wilderness and must be bought again.
 * Founding and outpost cells have no deeds: they're tied to their founder.
 */
public final class DeedItem extends Item {
    public DeedItem(Properties properties) {
        super(properties);
    }

    /** A deed for cell with the given serial (see ClaimState.mintDeed). */
    public static ItemStack create(CellPos cell, long serial, String biome) {
        ItemStack stack = new ItemStack(ClaimEvents.DEED.get());
        CompoundTag tag = new CompoundTag();
        tag.putInt("cell_x", cell.x());
        tag.putInt("cell_z", cell.z());
        tag.putLong("serial", serial);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Land Deed: " + describe(cell)));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal(biome + ", deed no. " + serial).withStyle(ChatFormatting.GRAY),
                Component.literal("Right-click: the cell becomes yours").withStyle(ChatFormatting.GOLD),
                Component.literal("If this deed is destroyed, the cell returns to the wild").withStyle(ChatFormatting.RED))));
        return stack;
    }

    static String describe(CellPos cell) {
        var s = Claims.session();
        int b = s == null ? 0 : s.layout().cellBlocks();
        return "cell at " + (cell.x() * b + b / 2) + ", " + (cell.z() * b + b / 2);
    }

    public static @Nullable CellPos cell(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return null;
        CompoundTag t = d.copyTag();
        if (t.getLongOr("serial", 0L) == 0L) return null;
        return new CellPos(t.getIntOr("cell_x", 0), t.getIntOr("cell_z", 0));
    }

    static long serial(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? 0L : d.copyTag().getLongOr("serial", 0L);
    }

    /** Is this the live deed for its cell? */
    public static boolean live(ItemStack stack) {
        var s = Claims.session();
        CellPos cell = cell(stack);
        return s != null && cell != null && s.state().deedSerial(cell) == serial(stack) && s.state().map().owner(cell).isPresent();
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        String msg = redeem(p, p.getItemInHand(hand));
        p.sendSystemMessage(Component.literal(msg).withStyle(msg.startsWith(TAKEN) ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        return msg.startsWith(TAKEN) ? InteractionResult.SUCCESS_SERVER : InteractionResult.FAIL;
    }

    static final String TAKEN = "The cell is yours";

    /** Makes the deed's holder the cell's owner, or says why not. Starts with "The cell is yours" on success. The deed is kept. */
    public static String redeem(ServerPlayer p, ItemStack stack) {
        var s = Claims.session();
        if (s == null) return "Deeds only work in a Dominion world.";
        CellPos cell = cell(stack);
        if (cell == null) return "This deed is blank or from an older version of Dominion, and isn't worth anything.";
        // Founding and outpost cells are never held by deed, whatever an old deed says.
        if (!live(stack) || s.state().anchorOf(cell) != null) return "This deed is void: the " + describe(cell) + " has a newer deed, or went back to the wild.";
        UUID owner = s.state().map().owner(cell).orElse(null);
        if (p.getUUID().equals(owner)) return "You already own the " + describe(cell) + ". Keep this deed safe: whoever uses it takes the cell.";
        if (s.state().map().cellsOf(p.getUUID()).isEmpty()) return "Found your territory with the Founding Stone before holding land by deed.";
        s.state().map().forceClaim(p.getUUID(), cell);
        s.state().setDirty();
        io.github.alexlacy.dominion.log.PlaytestLog.claim(p, "deed from " + (owner == null ? "nobody" : Claims.nameOf(owner)), cell.x(), cell.z(),
                s.state().map().cellsOf(p.getUUID()).size(), 0, "deed " + serial(stack));
        var server = p.level().getServer();
        ServerPlayer from = server == null || owner == null ? null : server.getPlayerList().getPlayer(owner);
        if (from != null) from.sendSystemMessage(Component.literal(p.getName().getString() + " used the deed to your " + describe(cell) + ". It's theirs now.").withStyle(ChatFormatting.RED));
        return TAKEN + ": the " + describe(cell) + " now belongs to you. Keep the deed safe: whoever uses it takes the cell.";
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
        if (sl.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) {
            if (dropDeeds(p) > 0) p.sendSystemMessage(Component.literal("Your land deeds fell where you died.").withStyle(ChatFormatting.RED));
        }
    }
}
