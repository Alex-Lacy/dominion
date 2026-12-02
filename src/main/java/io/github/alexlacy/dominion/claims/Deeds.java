package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.CellPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Deeds and the Founding Altar over time:
 * <ul>
 * <li>Buying a cell mints its deed ({@link #mint}).</li>
 * <li>A deed destroyed as a dropped item (burnt, despawned, cactus, void, explosion), on its own or inside a
 * bundle or shulker box, sends its cell back to the wilderness.</li>
 * <li>A Founding Altar that hasn't stood in its founder's home cells for altarGraceDays makes the territory
 * decay: one cell every altarDecayHours, bought cells first, until nothing is left or the altar is back.</li>
 * </ul>
 */
public final class Deeds {
    private Deeds() {}

    /** Mints the deed for a cell just bought. */
    public static ItemStack mint(CellPos cell) {
        var s = Claims.requireSession();
        long serial = s.state().mintDeed(cell);
        String biome = Claims.shortName(s.survey().cell(cell).mainBiome());
        return DeedItem.create(cell, serial, biome);
    }

    /** Puts a stack in the player's inventory, or at their feet if it's full. */
    public static void give(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) {
            var drop = new ItemEntity(p.level(), p.getX(), p.getY() + 0.5, p.getZ(), stack);
            drop.setPickUpDelay(0);
            p.level().addFreshEntity(drop);
        }
    }

    // ----- destroyed deeds -----

    static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity item) || event.getLevel().isClientSide()) return;
        Entity.RemovalReason why = item.getRemovalReason();
        if (why != Entity.RemovalReason.KILLED && why != Entity.RemovalReason.DISCARDED) return;
        // Picked up, hoppered or merged items are emptied before they're discarded; a full stack here is being destroyed.
        ItemStack stack = item.getItem();
        if (stack.isEmpty()) return;
        List<ItemStack> deeds = new ArrayList<>();
        collect(stack, deeds, 0);
        List<ItemStack> stones = new ArrayList<>();
        for (ItemStack d : deeds) {
            if (d.is(ClaimEvents.TREATY.get())) Treaties.destroyed(d, item.level().getServer());
            else if (isStone(d)) stones.add(d.copy());
            else destroyed(d, item.level().getServer());
        }
        // Stones can't burn or blow up (see onJoin), but the void still takes them: send them back to whoever dropped them.
        if (!stones.isEmpty() && item.getOwner() instanceof ServerPlayer thrower) {
            Parcels.send(item.level().getServer(), thrower.getUUID(), stones, "your stone, which fell out of the world");
        }
    }

    static boolean isStone(ItemStack s) {
        return s.is(ClaimEvents.FOUNDING_STONE.get()) || s.is(ClaimEvents.OUTPOST_STONE.get());
    }

    /** A dropped Founding or Outpost Stone is indestructible: no fire, lava, cactus, explosion or despawning. */
    static void onJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ItemEntity item) || !isStone(item.getItem())) return;
        item.setUnlimitedLifetime();
    }

    /** Nothing hurts a dropped stone: fire, lava, cactus, explosions. (The void still takes it; see onLeave.) */
    static void onStoneHurt(net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent event) {
        if (event.getEntity() instanceof ItemEntity item && isStone(item.getItem())) event.setInvulnerable(true);
    }

    /** Deeds and treaty copies in a stack, including inside bundles and shulker boxes (and those inside them). */
    static void collect(ItemStack stack, List<ItemStack> out, int depth) {
        if (stack.isEmpty() || depth > 4) return;
        if (stack.is(ClaimEvents.DEED.get()) || stack.is(ClaimEvents.TREATY.get()) || isStone(stack)) out.add(stack);
        var container = stack.get(DataComponents.CONTAINER);
        if (container != null) container.nonEmptyItemCopyStream().forEach(s -> collect(s, out, depth + 1));
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) bundle.itemCopies().forEach(s -> collect(s, out, depth + 1));
    }

    /** A deed was destroyed: if it was the live one, its cell goes back to the wild. */
    public static boolean destroyed(ItemStack deed, MinecraftServer server) {
        var s = Claims.session();
        if (s == null || !DeedItem.live(deed)) return false;
        CellPos cell = DeedItem.cell(deed);
        UUID owner = s.state().map().owner(cell).orElse(null);
        release(cell);
        ServerPlayer p = server == null || owner == null ? null : server.getPlayerList().getPlayer(owner);
        if (p != null) p.sendSystemMessage(Component.literal("The deed to your " + DeedItem.describe(cell) + " was destroyed. The cell is wilderness again.").withStyle(ChatFormatting.RED));
        return true;
    }

    /** Sends a cell back to the wilderness and voids its deed. */
    public static void release(CellPos cell) {
        var s = Claims.requireSession();
        LandReverts.queue(cell); // its altar, posts and tables come down on the next tick check
        s.state().map().release(cell);
        s.state().voidDeed(cell);
        s.state().setDirty();
    }

    // ----- the altar -----

    static long now() {
        return System.currentTimeMillis();
    }

    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 100 != 0) return;
        var s = Claims.session();
        if (s == null) return;
        ServerLevel level = event.getServer().overworld();
        LandReverts.drain(event.getServer());
        checkAltars(level);
        if (event.getServer().getTickCount() % 1200 == 0) {
            long t = now();
            for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) Claims.requireSession().state().seen(p.getUUID(), t);
            decay(event.getServer(), t);
            offlineDecay(event.getServer(), t);
        }
    }

    /** An altar whose block is gone (mined: the stone comes back) starts that 3x3's grace clock. */
    public static void checkAltars(ServerLevel level) {
        var st = Claims.requireSession().state();
        for (var a : st.anchors()) {
            BlockPos pos = a.altar;
            if (pos == null || !level.isLoaded(pos)) continue;
            var block = a.home ? ClaimEvents.FOUNDING_ALTAR.get() : ClaimEvents.OUTPOST_ALTAR.get();
            if (!level.getBlockState(pos).is(block)) {
                st.altarRemoved(a, now());
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(a.owner);
                if (p != null) p.sendSystemMessage(Component.literal((a.home ? "Your Founding Altar is gone. Set it down again in your home cells within "
                        : "Your outpost's altar is gone. Set the Outpost Stone down again in that outpost within ")
                        + graceText() + ", or the land starts to fall away.").withStyle(ChatFormatting.RED));
            }
        }
    }

    static String graceText() {
        int h = DominionConfig.ALTAR_GRACE_HOURS.getAsInt();
        return h % 24 == 0 ? (h / 24) + (h == 24 ? " day" : " days") : h + " hours";
    }

    /**
     * Each 3x3 whose altar has been away longer than the grace period loses a cell per decay period: a home
     * territory loses its bought cells first (farthest first) and then its founding cells; an outpost loses its
     * own cell. Returns the cells released.
     */
    public static int decay(MinecraftServer server, long now) {
        var st = Claims.requireSession().state();
        long grace = DominionConfig.ALTAR_GRACE_HOURS.getAsInt() * 3_600_000L;
        long period = DominionConfig.ALTAR_DECAY_HOURS.getAsInt() * 3_600_000L;
        int released = 0;
        for (var a : st.anchors()) {
            if (a.altar != null || a.lostSince == 0 || now - a.lostSince < grace) continue;
            long last = Math.max(a.lastDecay, a.lostSince + grace - period);
            if (now - last < period) continue;
            List<CellPos> cells = new ArrayList<>();
            for (CellPos c : st.map().cellsOf(a.owner)) {
                var owner3x3 = st.anchorOf(c);
                if (a.home ? owner3x3 == null || owner3x3 == a : owner3x3 == a) cells.add(c);
            }
            if (cells.isEmpty()) continue;
            cells.sort(Comparator.<CellPos>comparingInt(c -> st.anchorOf(c) == null ? 0 : 1)
                    .thenComparing(Comparator.comparingLong((CellPos c) -> c.chebyshevDistance(a.centre)).reversed()));
            CellPos gone = cells.get(0);
            a.lastDecay = now;
            release(gone);
            st.forgetCore(gone);
            released++;
            ServerPlayer p = server.getPlayerList().getPlayer(a.owner);
            if (p != null) p.sendSystemMessage(Component.literal("Without its " + (a.home ? "Founding Altar" : "outpost altar") + " your land is falling away: the "
                    + DeedItem.describe(gone) + " is wilderness again. Set the altar down to stop it.").withStyle(ChatFormatting.RED));
        }
        return released;
    }

    /**
     * Offline decay (offlineDecay, off by default): a player away for offlineDecayDays loses a cell, then one more
     * every offlineDecayEveryDays, bought cells first (farthest from home first), then founding cells. Logging in
     * stops it. Returns how many cells went.
     */
    public static int offlineDecay(MinecraftServer server, long now) {
        if (!DominionConfig.OFFLINE_DECAY.getAsBoolean()) return 0;
        var st = Claims.requireSession().state();
        long first = DominionConfig.OFFLINE_DECAY_DAYS.getAsInt() * 86_400_000L, every = DominionConfig.OFFLINE_DECAY_EVERY_DAYS.getAsInt() * 86_400_000L;
        int released = 0;
        for (UUID owner : new java.util.HashSet<>(st.map().all().values())) {
            if (server.getPlayerList().getPlayer(owner) != null) continue;
            long seen = st.lastSeen(owner);
            if (seen == 0) {
                st.seen(owner, now); // land from before this was tracked: start the clock now
                continue;
            }
            if (now - seen < first) continue;
            long last = st.lastOfflineDecay(owner);
            if (last != 0 && now - last < every) continue;
            List<CellPos> cells = new ArrayList<>(st.map().cellsOf(owner));
            if (cells.isEmpty()) continue;
            CellPos home = cells.get(0);
            for (var a : st.anchors()) if (a.owner.equals(owner) && a.home) home = a.centre;
            final CellPos h = home;
            cells.sort(Comparator.<CellPos>comparingInt(c -> st.anchorOf(c) == null ? 0 : 1)
                    .thenComparing(Comparator.comparingLong((CellPos c) -> c.chebyshevDistance(h)).reversed()));
            CellPos gone = cells.get(0);
            release(gone);
            st.forgetCore(gone);
            st.offlineDecayed(owner, now);
            released++;
        }
        return released;
    }
}
