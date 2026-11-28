package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.Treaty;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * A treaty table in someone's land. The owner (the host) puts in a sheet of paper, picks the tier and writes the
 * terms; a visitor (the guest) opens the other side and reads them. When both have signed the same draft, the
 * paper becomes two copies of the treaty, one in each pack, and the guest may do in the host's land what the
 * tier allows. Like the trading post: any change to the draft clears both signatures, a signature within a
 * second of a change is refused, and one person per side may have it open.
 */
public class TreatyTableBlockEntity extends BlockEntity {
    public static final int SETTLE_TICKS = 20;

    final SimpleContainer paper = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            changed();
        }

        @Override
        public boolean stillValid(Player player) {
            return level != null && level.getBlockEntity(worldPosition) == TreatyTableBlockEntity.this
                    && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition)) <= 64;
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return stack.is(Items.PAPER);
        }
    };
    Treaty.Tier tier = Treaty.Tier.PASSAGE;
    String terms = "";
    boolean hostSigned, guestSigned;
    private long lastChange;
    private @Nullable UUID hostViewer, guestViewer;
    /** The players at the table now (not saved). */
    private @Nullable ServerPlayer hostPlayer, guestPlayer;
    private String guestName = "";

    public TreatyTableBlockEntity(BlockPos pos, BlockState state) {
        super(ClaimEvents.TREATY_TABLE_ENTITY.get(), pos, state);
    }

    private void changed() {
        hostSigned = guestSigned = false;
        if (level != null) lastChange = level.getGameTime();
        setChanged();
    }

    public @Nullable UUID landOwner() {
        return Claims.session() == null ? null : Claims.owner(Claims.cellAt(worldPosition));
    }

    public boolean open() {
        return hostViewer != null || guestViewer != null;
    }

    public String guestName() {
        return guestName;
    }

    public Treaty.Tier tier() {
        return tier;
    }

    public String terms() {
        return terms;
    }

    public boolean hostSigned() {
        return hostSigned;
    }

    public boolean guestSigned() {
        return guestSigned;
    }

    public SimpleContainer paperSlot() {
        return paper;
    }

    /** For tests: let the last change settle. */
    public void settle() {
        lastChange = Long.MIN_VALUE / 2;
    }

    public @Nullable String join(ServerPlayer p, boolean asHost) {
        if (asHost) {
            if (hostViewer != null && !hostViewer.equals(p.getUUID())) return "The owner's side of this table is already open.";
            hostViewer = p.getUUID();
            hostPlayer = p;
        } else {
            if (guestViewer != null && !guestViewer.equals(p.getUUID())) return guestName + " is at this table now. Wait your turn.";
            guestViewer = p.getUUID();
            guestPlayer = p;
            guestName = p.getName().getString();
            hostSigned = guestSigned = false;
        }
        setChanged();
        sync();
        return null;
    }

    public void leave(Player p, boolean asHost) {
        if (asHost) {
            if (p.getUUID().equals(hostViewer)) {
                hostViewer = null;
                hostPlayer = null;
            }
        } else if (p.getUUID().equals(guestViewer)) {
            guestViewer = null;
            guestPlayer = null;
            guestName = "";
        }
        hostSigned = guestSigned = false;
        setChanged();
        sync();
    }

    /** The host changes the draft. */
    public void draft(Player p, Treaty.Tier newTier, String newTerms) {
        if (!p.getUUID().equals(hostViewer)) return;
        String clean = Treaty.Table.clean(newTerms);
        if (newTier == Treaty.Tier.NONE) newTier = Treaty.Tier.PASSAGE;
        if (newTier == tier && clean.equals(terms)) return;
        tier = newTier;
        terms = clean;
        changed();
        sync();
    }

    public void cycleTier(Player p) {
        Treaty.Tier[] all = Treaty.Tier.values();
        Treaty.Tier next = all[tier.ordinal() % (all.length - 1) + 1]; // PASSAGE -> TRUST -> ALLIANCE -> PASSAGE
        draft(p, next, terms);
    }

    /** Sign (or take the signature back). Returns a message for the signer, or null. */
    public @Nullable String sign(ServerPlayer p, boolean asHost) {
        if (level == null) return null;
        boolean now = asHost ? !hostSigned : !guestSigned;
        if (now) {
            if (hostViewer == null || guestViewer == null) return "A treaty needs both of you at the table: the owner and the guest.";
            if (!paper.getItem(0).is(Items.PAPER)) return "Put a sheet of paper in the table first (the owner's slot).";
            if (level.getGameTime() - lastChange < SETTLE_TICKS) return "The draft just changed. Read it over, then sign.";
        }
        if (asHost) hostSigned = now;
        else guestSigned = now;
        setChanged();
        if (hostSigned && guestSigned) conclude();
        return null;
    }

    private void conclude() {
        ServerPlayer host = hostPlayer, guest = guestPlayer;
        UUID owner = landOwner();
        if (host == null || guest == null || owner == null || !owner.equals(host.getUUID())) {
            hostSigned = guestSigned = false;
            return;
        }
        concludeFor(host, guest);
    }

    /** Signs the treaty between these two now (the smoke test calls this with its test players). */
    public void concludeFor(ServerPlayer host, ServerPlayer guest) {
        ItemStack sheets = paper.getItem(0).copy();
        sheets.shrink(1);
        paper.setItem(0, sheets.isEmpty() ? ItemStack.EMPTY : sheets); // also clears both signatures
        ItemStack[] copies = Treaties.conclude(host.getUUID(), host.getName().getString(), guest.getUUID(), guest.getName().getString(), tier, terms);
        Deeds.give(host, copies[0]);
        Deeds.give(guest, copies[1]);
        String what = "Treaty of " + tier.title() + " signed: " + guest.getName().getString() + " may now use " + tier.allows
                + " in " + host.getName().getString() + "'s land. Each of you has a copy; if either is destroyed, the treaty is void.";
        host.sendSystemMessage(Component.literal(what).withStyle(ChatFormatting.GREEN));
        guest.sendSystemMessage(Component.literal(what).withStyle(ChatFormatting.GREEN));
        setChanged();
        sync();
    }

    /** Sends the draft's words to whoever has the table open (tier and signatures go by the menu's data slots). */
    void sync() {
        var msg = new TreatyDraftPayload(tier.ordinal(), terms, guestName);
        for (ServerPlayer p : new ServerPlayer[] {hostPlayer, guestPlayer}) {
            if (p != null && !(p instanceof net.neoforged.neoforge.common.util.FakePlayer)) PacketDistributor.sendToPlayer(p, msg);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) Containers.dropContents(level, pos, paper);
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        paper.clearContent();
        ContainerHelper.loadAllItems(in, paper.getItems());
        Treaty.Tier t = Treaty.Tier.byId(in.getStringOr("tier", "passage"));
        tier = t == null || t == Treaty.Tier.NONE ? Treaty.Tier.PASSAGE : t;
        terms = in.getStringOr("terms", "");
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, paper.getItems());
        out.putString("tier", tier.id);
        out.putString("terms", terms);
    }
}
