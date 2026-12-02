package io.github.alexlacy.dominion.claims;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The trading post screen's menu: the owner's side (two rows), the visitor's side (two rows), then the player's
 * inventory. Only your own side's slots take or give items; the other side is for looking.
 */
public class TradingPostMenu extends AbstractContainerMenu {
    public static final int SIDE = TradingPostBlockEntity.SIDE;
    /** Where the slots sit on the screen. */
    public static final int OWNER_Y = 29, VISITOR_Y = 81, INV_Y = 151;

    public final boolean asOwner;
    public final BlockPos pos;
    public final String ownerName;
    private final @Nullable TradingPostBlockEntity post;
    private final DataSlot ownerAccepts, visitorAccepts;
    /** The visitor's name, sent once (the client can't see the block entity's fields). */
    public final String visitorName;

    /** Client side: built from what the server sent. */
    public TradingPostMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, null, buf.readBlockPos(), buf.readBoolean(), buf.readUtf(), buf.readUtf());
    }

    /** Server side. */
    public TradingPostMenu(int id, Inventory inv, TradingPostBlockEntity post, boolean asOwner, String ownerName, String visitorName) {
        this(id, inv, post, post.getBlockPos(), asOwner, ownerName, visitorName);
    }

    private TradingPostMenu(int id, Inventory inv, @Nullable TradingPostBlockEntity post, BlockPos pos, boolean asOwner, String ownerName, String visitorName) {
        super(ClaimEvents.TRADING_POST_MENU.get(), id);
        this.post = post;
        this.pos = pos;
        this.asOwner = asOwner;
        this.ownerName = ownerName;
        this.visitorName = visitorName;
        Container o = post != null ? post.owner : new SimpleContainer(SIDE);
        Container v = post != null ? post.visitor : new SimpleContainer(SIDE);
        for (int i = 0; i < SIDE; i++) addSlot(new SideSlot(o, i, 8 + (i % 9) * 18, OWNER_Y + (i / 9) * 18, asOwner));
        for (int i = 0; i < SIDE; i++) addSlot(new SideSlot(v, i, 8 + (i % 9) * 18, VISITOR_Y + (i / 9) * 18, !asOwner));
        addStandardInventorySlots(inv, 8, INV_Y);
        if (post != null) {
            ownerAccepts = addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    return post.ownerAccepts ? 1 : 0;
                }

                @Override
                public void set(int value) {}
            });
            visitorAccepts = addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    return post.visitorAccepts ? 1 : 0;
                }

                @Override
                public void set(int value) {}
            });
        } else {
            ownerAccepts = addDataSlot(DataSlot.standalone());
            visitorAccepts = addDataSlot(DataSlot.standalone());
        }
    }

    public boolean ownerAccepts() {
        return ownerAccepts.get() != 0;
    }

    public boolean visitorAccepts() {
        return visitorAccepts.get() != 0;
    }

    /** A slot on one side of the post: usable only by that side's trader. */
    static final class SideSlot extends Slot {
        final boolean mine;

        SideSlot(Container c, int idx, int x, int y, boolean mine) {
            super(c, idx, x, y);
            this.mine = mine;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return mine;
        }

        @Override
        public boolean mayPickup(Player player) {
            return mine;
        }
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return !(slot instanceof SideSlot s) || s.mine;
    }

    /** Button 0: Accept (or take the accept back). */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != 0 || post == null || !(player instanceof ServerPlayer sp)) return false;
        String msg = post.accept(sp, asOwner);
        if (msg != null) sp.sendSystemMessage(net.minecraft.network.chat.Component.literal(msg).withStyle(net.minecraft.ChatFormatting.YELLOW));
        return true;
    }

    /** Shift-click: between your pack and your own side only. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int mineStart = asOwner ? 0 : SIDE, mineEnd = mineStart + SIDE, invStart = 2 * SIDE, invEnd = slots.size();
        if (index < invStart) {
            if (!(slot instanceof SideSlot s && s.mine)) return ItemStack.EMPTY;
            if (!moveItemStackTo(stack, invStart, invEnd, true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, mineStart, mineEnd, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (post == null) return true;
        if (post.isRemoved() || !post.owner.stillValid(player)) return false;
        var owner = post.landOwner();
        boolean isOwner = owner != null && owner.equals(player.getUUID());
        return isOwner == asOwner;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (post != null) post.leave(player, asOwner);
    }
}
