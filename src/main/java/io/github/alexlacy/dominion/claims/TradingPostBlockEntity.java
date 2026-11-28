package io.github.alexlacy.dominion.claims;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A trading post on a territory's border: two sides of {@link #SIDE} slots, one for the land's owner and one for
 * a visitor. Each puts goods on their own side and presses Accept; when both have accepted the same offer, the
 * sides swap and each takes their new goods out at leisure.
 *
 * <p>Rules that keep it honest: any change to either side clears both accepts, and an accept pressed within a
 * second of a change is refused (so a last-instant swap can't slip past). The visitor side belongs to one
 * visitor at a time, until they empty it. One person per side may have it open. Breaking the post (which only
 * the owner or an ally can, and not while it's open) drops the owner's side and sends the visitor's side back
 * to the visitor, now or when they next log in.
 */
public class TradingPostBlockEntity extends BlockEntity {
    public static final int SIDE = 18;
    /** Ticks after a change before an accept counts. */
    public static final int SETTLE_TICKS = 20;

    final SimpleContainer owner = side();
    final SimpleContainer visitor = side();
    private @Nullable UUID visitorId;
    private String visitorName = "";
    boolean ownerAccepts, visitorAccepts;
    private long lastChange;
    /** Who has each side open now. Not saved: a reload closes every screen. */
    private @Nullable UUID ownerViewer, visitorViewer;
    private boolean swapping;

    public TradingPostBlockEntity(BlockPos pos, BlockState state) {
        super(ClaimEvents.TRADING_POST_ENTITY.get(), pos, state);
    }

    private SimpleContainer side() {
        return new SimpleContainer(SIDE) {
            @Override
            public void setChanged() {
                super.setChanged();
                changed();
            }

            @Override
            public boolean stillValid(Player player) {
                return level != null && level.getBlockEntity(worldPosition) == TradingPostBlockEntity.this
                        && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition)) <= 64;
            }
        };
    }

    private void changed() {
        if (!swapping) {
            ownerAccepts = false;
            visitorAccepts = false;
        }
        if (level != null) lastChange = level.getGameTime();
        setChanged();
    }

    /** The land's owner now: whoever holds the post's cell (a deed can change it). */
    public @Nullable UUID landOwner() {
        return Claims.session() == null ? null : Claims.owner(Claims.cellAt(worldPosition));
    }

    /** For tests: let the last change settle, as if a second had passed. */
    public void settle() {
        lastChange = Long.MIN_VALUE / 2;
    }

    public SimpleContainer ownerSide() {
        return owner;
    }

    public SimpleContainer visitorSide() {
        return visitor;
    }

    public boolean ownerAccepts() {
        return ownerAccepts;
    }

    public boolean visitorAccepts() {
        return visitorAccepts;
    }

    public @Nullable UUID visitorId() {
        return visitorId;
    }

    public String visitorName() {
        return visitorName;
    }

    public boolean open() {
        return ownerViewer != null || visitorViewer != null;
    }

    /** Why this player can't open the post now, or null. Records them as the side's viewer if they can. */
    public @Nullable String join(ServerPlayer p, boolean asOwner) {
        if (asOwner) {
            if (ownerViewer != null && !ownerViewer.equals(p.getUUID())) return "The owner's side is already open.";
            ownerViewer = p.getUUID();
            return null;
        }
        if (visitorId != null && !visitorId.equals(p.getUUID()) && !visitor.isEmpty()) {
            return visitorName + "'s goods are on the visitor side. The post is free once they take them out.";
        }
        if (visitorViewer != null && !visitorViewer.equals(p.getUUID())) return "Someone else is trading here now.";
        visitorViewer = p.getUUID();
        if (!p.getUUID().equals(visitorId)) {
            visitorId = p.getUUID();
            visitorName = p.getName().getString();
            ownerAccepts = visitorAccepts = false;
            setChanged();
        }
        return null;
    }

    /** A viewer closed the screen: their accept lapses, and an empty visitor side is free for the next visitor. */
    public void leave(Player p, boolean asOwner) {
        if (asOwner) {
            if (p.getUUID().equals(ownerViewer)) ownerViewer = null;
        } else if (p.getUUID().equals(visitorViewer)) {
            visitorViewer = null;
        }
        ownerAccepts = visitorAccepts = false;
        if (visitorViewer == null && visitor.isEmpty()) {
            visitorId = null;
            visitorName = "";
        }
        setChanged();
    }

    /** Accept pressed (or pressed again to take it back). Returns a message for the presser, or null. */
    public @Nullable String accept(ServerPlayer p, boolean asOwner) {
        if (level == null) return null;
        boolean now = asOwner ? !ownerAccepts : !visitorAccepts;
        if (now && level.getGameTime() - lastChange < SETTLE_TICKS) return "The offer just changed. Look it over, then accept.";
        if (now && (ownerViewer == null || visitorViewer == null)) return "Both traders need the post open to accept.";
        if (now && owner.isEmpty() && visitor.isEmpty()) return "Both sides are empty.";
        if (asOwner) ownerAccepts = now;
        else visitorAccepts = now;
        setChanged();
        if (ownerAccepts && visitorAccepts) swap();
        return null;
    }

    private void swap() {
        if (level instanceof ServerLevel sl) TradeLog.record(sl.getServer(), owner, visitor);
        swapping = true;
        for (int i = 0; i < SIDE; i++) {
            ItemStack a = owner.getItem(i);
            owner.setItem(i, visitor.getItem(i));
            visitor.setItem(i, a);
        }
        swapping = false;
        ownerAccepts = visitorAccepts = false;
        setChanged();
        if (level instanceof ServerLevel sl) {
            for (UUID id : new UUID[] {ownerViewer, visitorViewer}) {
                ServerPlayer sp = id == null ? null : sl.getServer().getPlayerList().getPlayer(id);
                if (sp != null) sp.sendSystemMessage(Component.literal("Trade done. Your new goods are on your side of the post: take them out.").withStyle(ChatFormatting.GREEN));
            }
        }
    }

    /** The post is coming down: the owner's side drops, the visitor's side goes back to the visitor. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel sl) {
            Containers.dropContents(level, pos, owner);
            if (!visitor.isEmpty()) {
                if (visitorId != null) Parcels.send(sl.getServer(), visitorId, visitor.removeAllItems(), "your goods from the trading post at " + pos.toShortString() + ", which was taken down");
                else Containers.dropContents(level, pos, visitor);
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        owner.clearContent();
        visitor.clearContent();
        // Both sides are saved as one list: the owner's slots, then the visitor's.
        net.minecraft.core.NonNullList<ItemStack> all = net.minecraft.core.NonNullList.withSize(2 * SIDE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, all);
        for (int i = 0; i < SIDE; i++) {
            owner.getItems().set(i, all.get(i));
            visitor.getItems().set(i, all.get(SIDE + i));
        }
        String id = in.getStringOr("visitor_id", "");
        visitorId = id.isEmpty() ? null : UUID.fromString(id);
        visitorName = in.getStringOr("visitor_name", "");
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        net.minecraft.core.NonNullList<ItemStack> all = net.minecraft.core.NonNullList.withSize(2 * SIDE, ItemStack.EMPTY);
        for (int i = 0; i < SIDE; i++) {
            all.set(i, owner.getItems().get(i));
            all.set(SIDE + i, visitor.getItems().get(i));
        }
        ContainerHelper.saveAllItems(out, all);
        if (visitorId != null) out.putString("visitor_id", visitorId.toString());
        out.putString("visitor_name", visitorName);
    }
}
