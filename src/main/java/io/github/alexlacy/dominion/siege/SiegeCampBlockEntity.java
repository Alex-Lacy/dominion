package io.github.alexlacy.dominion.siege;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.claims.Claims;
import io.github.alexlacy.dominion.core.CellPos;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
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

/** One siege camp: who's besieging which cell, how far along it is, and its supplies (one row of nine). */
public class SiegeCampBlockEntity extends BlockEntity {
    public static final int SLOTS = 9;
    final SimpleContainer supplies = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            SiegeCampBlockEntity.this.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return level != null && level.getBlockEntity(worldPosition) == SiegeCampBlockEntity.this
                    && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition)) <= 64;
        }
    };
    private @Nullable UUID attacker, defender;
    private @Nullable CellPos target;
    /** Seconds of progress (counted only while a defender is online), and hours of food paid for. */
    long progress;
    int paidHours;
    /** Seconds of progress the camp brought with it, before it first eats from its supplies. */
    long grace;
    private int lastQuarter;
    /** Set when the camp ends itself, so removal doesn't count twice. */
    private boolean ended;

    public SiegeCampBlockEntity(BlockPos pos, BlockState state) {
        super(io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP_ENTITY.get(), pos, state);
    }

    public void begin(UUID attacker, UUID defender, CellPos target) {
        this.attacker = attacker;
        this.defender = defender;
        this.target = target;
        // The camp comes provisioned: its first hours are paid for, so the attacker has time to stock it.
        // At most half the siege, so a camp always has to be fed at least once whatever the config says.
        this.grace = Math.min(DominionConfig.SIEGE_START_MINUTES.getAsInt() * 60L, needed() / 2);
        setChanged();
    }

    public SimpleContainer supplies() {
        return supplies;
    }

    public long progress() {
        return progress;
    }

    public @Nullable CellPos target() {
        return target;
    }

    static long needed() {
        return DominionConfig.SIEGE_HOURS.getAsInt() * 3600L;
    }

    public String status() {
        if (attacker == null || target == null || defender == null) return "An empty camp.";
        long need = needed();
        int pct = (int) Math.min(100, progress * 100 / Math.max(1, need));
        long paidLeft = Math.max(0, grace + paidHours * 3600L - progress) / 60;
        return Claims.nameOf(attacker) + "'s siege of " + Claims.nameOf(defender) + "'s cell " + target.x() + ", " + target.z() + ": " + pct
                + "% (" + (need - progress) / 60 + " minutes of " + Claims.nameOf(defender) + "'s online time left). Food: " + food()
                + " (" + DominionConfig.SIEGE_FOOD_PER_HOUR.getAsInt() + " an hour), and " + paidLeft + " minutes already provisioned.";
    }

    int food() {
        int n = 0;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack st = supplies.getItem(i);
            if (st.has(DataComponents.FOOD)) n += st.getCount();
        }
        return n;
    }

    private boolean eat(int amount) {
        if (food() < amount) return false;
        for (int i = 0; i < SLOTS && amount > 0; i++) {
            ItemStack st = supplies.getItem(i);
            if (!st.has(DataComponents.FOOD)) continue;
            int take = Math.min(amount, st.getCount());
            st.shrink(take);
            amount -= take;
        }
        supplies.setChanged();
        return true;
    }

    /** Once a second (from the block's ticker), on the server. */
    public void tick() {
        if (!(level instanceof ServerLevel sl) || level.getGameTime() % 20 != 0) return;
        if (attacker == null || defender == null || target == null) return;
        if (!Sieges.enabled()) return;
        advance(sl, 1);
    }

    /** Moves the siege on by this many seconds, if a defender is online. Public so the smoke test can run an hour at once. */
    public void advance(ServerLevel sl, long seconds) {
        var server = sl.getServer();
        if (!defender.equals(Claims.owner(target))) {
            collapse(sl, "the cell it besieged changed hands");
            return;
        }
        if (!Sieges.defendersOnline(server, defender) && !forceOnline) return;
        for (long s = 0; s < seconds; s++) {
            if (progress >= grace && paidHours <= (progress - grace) / 3600) {
                if (!eat(DominionConfig.SIEGE_FOOD_PER_HOUR.getAsInt())) {
                    collapse(sl, "it ran out of food");
                    return;
                }
                paidHours++;
            }
            progress++;
            if (progress >= needed()) {
                win(sl);
                return;
            }
        }
        int quarter = (int) (progress * 4 / needed());
        if (quarter > lastQuarter) {
            lastQuarter = quarter;
            Component m = Component.literal("Siege: " + status()).withStyle(ChatFormatting.GOLD);
            Sieges.tellDefenders(server, defender, m);
            ServerPlayer a = server.getPlayerList().getPlayer(attacker);
            if (a != null) a.sendSystemMessage(m);
        }
        setChanged();
    }

    /** For the smoke test: count progress as if a defender were online. */
    public boolean forceOnline;

    private void win(ServerLevel sl) {
        var s = Claims.session();
        if (s == null) return;
        var server = sl.getServer();
        s.state().map().forceClaim(attacker, target);
        ItemStack deed = io.github.alexlacy.dominion.claims.Deeds.mint(target); // the old deed is void now
        s.state().setDirty();
        io.github.alexlacy.dominion.claims.Parcels.send(server, attacker, java.util.List.of(deed), "the deed to the cell you took by siege");
        Component m = Component.literal(Claims.nameOf(attacker) + "'s siege succeeded: cell " + target.x() + ", " + target.z() + " now belongs to "
                + Claims.nameOf(attacker) + ". The old deed is void.").withStyle(ChatFormatting.RED);
        Sieges.tellDefenders(server, defender, m);
        finish(sl);
    }

    private void collapse(ServerLevel sl, String why) {
        var server = sl.getServer();
        Component m = Component.literal(Claims.nameOf(attacker) + "'s siege camp collapsed: " + why + ".").withStyle(ChatFormatting.YELLOW);
        Sieges.tellDefenders(server, defender, m);
        ServerPlayer a = server.getPlayerList().getPlayer(attacker);
        if (a != null) a.sendSystemMessage(m);
        finish(sl);
    }

    private void finish(ServerLevel sl) {
        ended = true;
        Sieges.end(sl.getServer(), attacker);
        sl.removeBlock(worldPosition, false); // drops the supplies (see preRemoveSideEffects)
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel sl) {
            Containers.dropContents(level, pos, supplies);
            if (!ended && attacker != null) {
                ended = true;
                Sieges.end(sl.getServer(), attacker);
                Component m = Component.literal(Claims.nameOf(attacker) + "'s siege camp at " + pos.getX() + ", " + pos.getZ() + " was broken. The siege is over.").withStyle(ChatFormatting.YELLOW);
                if (defender != null) Sieges.tellDefenders(sl.getServer(), defender, m);
                ServerPlayer a = sl.getServer().getPlayerList().getPlayer(attacker);
                if (a != null) a.sendSystemMessage(m);
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        supplies.clearContent();
        ContainerHelper.loadAllItems(in, supplies.getItems());
        String a = in.getStringOr("attacker", ""), d = in.getStringOr("defender", "");
        attacker = a.isEmpty() ? null : UUID.fromString(a);
        defender = d.isEmpty() ? null : UUID.fromString(d);
        target = in.getBooleanOr("has_target", false) ? new CellPos(in.getIntOr("target_x", 0), in.getIntOr("target_z", 0)) : null;
        progress = in.getLongOr("progress", 0);
        paidHours = in.getIntOr("paid_hours", 0);
        grace = in.getLongOr("grace", 0);
        lastQuarter = (int) (progress * 4 / needed());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, supplies.getItems());
        if (attacker != null) out.putString("attacker", attacker.toString());
        if (defender != null) out.putString("defender", defender.toString());
        out.putBoolean("has_target", target != null);
        if (target != null) {
            out.putInt("target_x", target.x());
            out.putInt("target_z", target.z());
        }
        out.putLong("progress", progress);
        out.putInt("paid_hours", paidHours);
        out.putLong("grace", grace);
    }
}
