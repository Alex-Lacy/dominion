package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.CellPos;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * Land that goes back to the wilderness (a lost deed, a missing altar, offline decay) takes its fixtures with
 * it, so nothing is left standing that nobody may break: altars are lifted (an outpost's stone goes back to its
 * owner; a homeless player gets a new Founding Stone as usual), and trading posts and claims tables are taken
 * down with everything on the owner's side and in the deed tray sent to the former owner, now or at their next
 * login. A visitor's goods on a post go back to that visitor.
 *
 * <p>Cells are queued when they revert and cleared on the next server tick check, because a deed can be destroyed
 * while its chunk is unloading, which is no time to load the cell's chunks.
 */
public final class LandReverts {
    private LandReverts() {}

    record Pending(CellPos cell, UUID owner, @Nullable BlockPos altar, boolean home) {}

    private static final ArrayDeque<Pending> QUEUE = new ArrayDeque<>();

    /** Called just before the cell is released, while the state still says whose it was. */
    static void queue(CellPos cell) {
        var s = Claims.session();
        if (s == null) return;
        UUID owner = s.state().map().owner(cell).orElse(null);
        if (owner == null) return;
        BlockPos altar = null;
        boolean home = false;
        for (var a : s.state().anchors()) {
            if (a.owner.equals(owner) && a.altar != null && Claims.cellAt(a.altar).equals(cell)) {
                altar = a.altar;
                home = a.home;
            }
        }
        QUEUE.add(new Pending(cell, owner, altar, home));
    }

    /** Clears every queued cell. Returns how many fixtures came down. */
    public static int drain(MinecraftServer server) {
        if (QUEUE.isEmpty() || Claims.session() == null) return 0;
        int n = 0;
        List<Pending> retry = new ArrayList<>();
        while (!QUEUE.isEmpty()) {
            Pending p = QUEUE.poll();
            int done = clear(server.overworld(), p);
            if (done < 0) retry.add(p); else n += done;
        }
        QUEUE.addAll(retry);
        return n;
    }

    static void forgetAll() {
        QUEUE.clear();
    }

    /** Clears one cell: how many fixtures came down, or -1 to try again later (a post was in use). */
    private static int clear(ServerLevel level, Pending p) {
        var s = Claims.session();
        // Bought back (or taken) in the meantime: the fixtures belong to the new owner now.
        if (s == null || s.state().map().owner(p.cell()).isPresent()) return 0;
        int n = 0;
        MinecraftServer server = level.getServer();
        if (p.altar() != null) {
            var block = p.home() ? ClaimEvents.FOUNDING_ALTAR.get() : ClaimEvents.OUTPOST_ALTAR.get();
            if (level.getBlockState(p.altar()).is(block)) {
                level.setBlock(p.altar(), Blocks.AIR.defaultBlockState(), 3);
                if (!p.home()) Parcels.send(server, p.owner(), List.of(new ItemStack(ClaimEvents.OUTPOST_STONE.get())),
                        "your Outpost Stone, from an outpost that went back to the wild");
                n++;
            }
        }
        int cb = s.layout().cellBlocks();
        int minX = p.cell().x() * cb, minZ = p.cell().z() * cb;
        List<BlockPos> fixtures = new ArrayList<>();
        for (int cx = minX >> 4; cx <= (minX + cb - 1) >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= (minZ + cb - 1) >> 4; cz++) {
                for (var be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    BlockPos pos = be.getBlockPos();
                    if (!Claims.cellAt(pos).equals(p.cell())) continue;
                    if (be instanceof TradingPostBlockEntity || be instanceof ClaimTableBlockEntity) fixtures.add(pos.immutable());
                }
            }
        }
        boolean busy = false;
        for (BlockPos pos : fixtures) {
            List<ItemStack> goods = new ArrayList<>();
            String what;
            if (level.getBlockEntity(pos) instanceof TradingPostBlockEntity post) {
                if (post.open()) { // someone is trading at it: take it down on a later check
                    busy = true;
                    continue;
                }
                goods.addAll(post.ownerSide().removeAllItems());
                goods.add(new ItemStack(ClaimEvents.TRADING_POST_ITEM.get()));
                what = "your trading post at " + pos.toShortString();
            } else if (level.getBlockEntity(pos) instanceof ClaimTableBlockEntity table) {
                goods.addAll(table.tray().removeAllItems());
                goods.add(new ItemStack(ClaimEvents.CLAIM_TABLE_ITEM.get()));
                what = "your claims table at " + pos.toShortString();
            } else {
                continue;
            }
            // Emptied first, so taking the block down drops nothing (a visitor's side still goes back to them).
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            Parcels.send(server, p.owner(), goods, what + " and what was in it, from land that went back to the wild");
            n++;
        }
        return busy ? -1 : n;
    }
}
