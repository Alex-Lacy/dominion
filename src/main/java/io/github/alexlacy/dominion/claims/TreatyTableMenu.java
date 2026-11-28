package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.Treaty;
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
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** The treaty table's menu: the paper slot (the owner's), then the player's inventory. Buttons: 0 sign, 1 next tier. */
public class TreatyTableMenu extends AbstractContainerMenu {
    public static final int PAPER_X = 8, PAPER_Y = 20, INV_Y = 124;

    public final boolean asHost;
    public final BlockPos pos;
    public final String hostName;
    private final @Nullable TreatyTableBlockEntity table;
    private final DataSlot tier, hostSigned, guestSigned;
    /** The draft as the client last heard it. */
    public String terms, guestName;

    public TreatyTableMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, null, buf.readBlockPos(), buf.readBoolean(), buf.readUtf());
        tier.set(buf.readVarInt());
        terms = buf.readUtf();
        guestName = buf.readUtf();
    }

    public TreatyTableMenu(int id, Inventory inv, TreatyTableBlockEntity table, boolean asHost, String hostName) {
        this(id, inv, table, table.getBlockPos(), asHost, hostName);
    }

    private TreatyTableMenu(int id, Inventory inv, @Nullable TreatyTableBlockEntity table, BlockPos pos, boolean asHost, String hostName) {
        super(ClaimEvents.TREATY_TABLE_MENU.get(), id);
        this.table = table;
        this.pos = pos;
        this.asHost = asHost;
        this.hostName = hostName;
        this.terms = table == null ? "" : table.terms();
        this.guestName = table == null ? "" : table.guestName();
        Container paper = table != null ? table.paper : new SimpleContainer(1);
        addSlot(new Slot(paper, 0, PAPER_X, PAPER_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return asHost && stack.is(Items.PAPER);
            }

            @Override
            public boolean mayPickup(Player player) {
                return asHost;
            }
        });
        addStandardInventorySlots(inv, 8, INV_Y);
        if (table != null) {
            tier = addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    return table.tier().ordinal();
                }

                @Override
                public void set(int value) {}
            });
            hostSigned = addDataSlot(flag(() -> table.hostSigned()));
            guestSigned = addDataSlot(flag(() -> table.guestSigned()));
        } else {
            tier = addDataSlot(DataSlot.standalone());
            hostSigned = addDataSlot(DataSlot.standalone());
            guestSigned = addDataSlot(DataSlot.standalone());
        }
    }

    private static DataSlot flag(java.util.function.BooleanSupplier f) {
        return new DataSlot() {
            @Override
            public int get() {
                return f.getAsBoolean() ? 1 : 0;
            }

            @Override
            public void set(int value) {}
        };
    }

    public Treaty.Tier tier() {
        Treaty.Tier[] all = Treaty.Tier.values();
        int i = tier.get();
        return i > 0 && i < all.length ? all[i] : Treaty.Tier.PASSAGE;
    }

    public boolean hostSigned() {
        return hostSigned.get() != 0;
    }

    public boolean guestSigned() {
        return guestSigned.get() != 0;
    }

    /** Server: the owner sent a new draft. */
    public void draft(Player p, int tierOrdinal, String newTerms) {
        if (table == null || !asHost) return;
        Treaty.Tier[] all = Treaty.Tier.values();
        table.draft(p, tierOrdinal > 0 && tierOrdinal < all.length ? all[tierOrdinal] : Treaty.Tier.PASSAGE, newTerms);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (table == null || !(player instanceof ServerPlayer sp)) return false;
        if (id == 0) {
            String msg = table.sign(sp, asHost);
            if (msg != null) sp.sendSystemMessage(net.minecraft.network.chat.Component.literal(msg).withStyle(net.minecraft.ChatFormatting.YELLOW));
            return true;
        }
        if (id == 1 && asHost) {
            table.cycleTier(sp);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !asHost) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == 0) {
            if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!stack.is(Items.PAPER) || !moveItemStackTo(stack, 0, 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (table == null) return true;
        if (table.isRemoved() || !table.paper.stillValid(player)) return false;
        var owner = table.landOwner();
        return (owner != null && owner.equals(player.getUUID())) == asHost;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (table != null) table.leave(player, asHost);
    }
}
