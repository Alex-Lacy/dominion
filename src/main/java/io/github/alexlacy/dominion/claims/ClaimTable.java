package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.planner.ClaimQuote;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Server side of the claim table: builds the map of cells around a table and pays for a cell chosen on it.
 * A player may pay for any open cell on the map (which pans across the whole continent) while standing within
 * {@link #REACH} blocks of the table, or for the cell they stand in from anywhere (as /claim pay does).
 */
public final class ClaimTable {
    /** Cells shown each way from the table's cell: a 15 x 15 map. */
    public static final int RADIUS = 7;
    public static final double REACH = 8;
    /** The table each player last opened. */
    private static final Map<UUID, BlockPos> OPENED = new HashMap<>();

    private ClaimTable() {}

    /** Right-click on a table: remember it and send the map. */
    public static void open(ServerPlayer p, BlockPos table) {
        if (Claims.session() == null) {
            p.sendSystemMessage(Component.literal("Claim tables only work in a Dominion world.").withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }
        if (p.level().dimension() != Level.OVERWORLD) {
            p.sendSystemMessage(Component.literal("Claim tables only work in the overworld.").withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }
        OPENED.put(p.getUUID(), table.immutable());
        CellPos here = Claims.cellAt(p.blockPosition());
        send(p, view(p, Claims.cellAt(table), table, here, ""));
    }

    /** /claim map: the map around the player, paying only for the cell they stand in. */
    public static void openHere(ServerPlayer p) {
        OPENED.remove(p.getUUID());
        CellPos here = Claims.cellAt(p.blockPosition());
        send(p, view(p, here, null, here, ""));
    }

    static void send(ServerPlayer p, ClaimMapPayload map) {
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer) return;
        PacketDistributor.sendToPlayer(p, map);
    }

    public static void clear() {
        OPENED.clear();
    }

    /** Is the player close enough to the table to pay from it, and is it still there? */
    public static boolean atTable(ServerPlayer p, @Nullable BlockPos table) {
        return table != null && p.level().getBlockState(table).is(ClaimEvents.CLAIM_TABLE.get())
                && p.distanceToSqr(Vec3.atCenterOf(table)) <= REACH * REACH;
    }

    /** The map centred on a cell. table is the table it was opened from, or null. */
    /** The cell's main biome, and a second one when it covers a fifth of the cell or more ("dark forest + stony peaks"). */
    static String mix(io.github.alexlacy.dominion.planner.ClaimSurvey.CellInfo info) {
        int total = info.biomes().values().stream().mapToInt(Integer::intValue).sum();
        var sorted = info.biomes().entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).toList();
        String main = Claims.shortName(info.mainBiome());
        if (sorted.size() > 1 && total > 0 && sorted.get(1).getValue() * 5 >= total) return main + " + " + Claims.shortName(sorted.get(1).getKey());
        return main;
    }

    public static ClaimMapPayload view(ServerPlayer p, CellPos centre, @Nullable BlockPos table, CellPos selected, String note) {
        var s = Claims.session();
        if (s == null) throw new IllegalStateException("not a Dominion world");
        ClaimMap map = s.state().map();
        UUID me = p.getUUID();
        int cb = s.layout().cellBlocks();
        CellPos here = Claims.cellAt(p.blockPosition());
        List<ClaimMapPayload.Cell> cells = new ArrayList<>();
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                CellPos c = new CellPos(centre.x() + dx, centre.z() + dz);
                var info = s.survey().cell(c);
                String biome = mix(info) + (info.coastal() ? ", coast" : "");
                UUID owner = map.owner(c).orElse(null);
                byte kind;
                String detail;
                if (owner != null) {
                    kind = owner.equals(me) ? ClaimMapPayload.MINE : ClaimMapPayload.OTHER;
                    detail = owner.equals(me) ? "§7Your land." : "§7Owned by §f" + Claims.nameOf(owner) + "§7 (" + io.github.alexlacy.dominion.core.PlayerColours.name(s.state().colour(owner)) + ").";
                } else if (!info.claimable() && !s.quotes().openSea()) {
                    kind = ClaimMapPayload.SEA;
                    detail = "§9Open sea can't be claimed.";
                } else {
                    ClaimMap.Result r = map.check(me, c);
                    ClaimQuote.Quote q = r == ClaimMap.Result.OK ? s.quotes().quote(map, me, c) : null;
                    if ((q == null || !q.ok()) && !info.claimable()) {
                        // Open sea out of reach: still drawn as sea.
                        kind = ClaimMapPayload.SEA;
                        detail = "§9Open sea. Claim it cell by cell out from your own land.";
                    } else if (q == null || !q.ok()) {
                        kind = ClaimMapPayload.WILD;
                        detail = "§7" + Claims.why(q == null ? r : q.check());
                    } else {
                        kind = ClaimMapPayload.OPEN;
                        List<String> missing = Claims.missing(p.getInventory(), q, storage(p, table));
                        // The colour codes (§) are drawn by the screen; gold is the price, green/red what you have.
                        detail = "§7Your claim #" + q.claimNumber() + " (each claim costs a little more).\n"
                                + "§7Price" + (q.infill() ? " (infill discount)" : "") + ":§6 " + ClaimCommands.items(q) + "."
                                + (missing.isEmpty() ? "\n§aYou have everything. Press Pay." : "\n§cStill needed:§f " + String.join(", ", missing) + ".");
                    }
                }
                // What grows and breeds there (and its ore), so nobody has to walk to each cell and type /claim.
                if (kind != ClaimMapPayload.SEA) {
                    String place = io.github.alexlacy.dominion.scarcity.GrowthRules.describeCell(p.level(), info.biomes(),
                            (double) c.x() * cb, (double) c.z() * cb, (c.x() + 1.0) * cb - 1, (c.z() + 1.0) * cb - 1);
                    if (place != null) {
                        for (String line : place.split("\n")) detail += (detail.isEmpty() ? "" : "\n") + "§7" + line;
                    }
                }
                // Strongholds aren't marked: whoever owns the land finds out with eyes of ender, like everyone else.
                String ownerName = owner == null ? "" : Claims.nameOf(owner);
                int rgb = owner == null ? 0 : io.github.alexlacy.dominion.core.PlayerColours.rgb(s.state().colour(owner));
                cells.add(new ClaimMapPayload.Cell(kind, biome, detail, ownerName, rgb));
            }
        }
        return new ClaimMapPayload(centre.x(), centre.z(), RADIUS, here.x(), here.z(), selected.x(), selected.z(),
                atTable(p, table), note, List.copyOf(cells));
    }

    /** Pays for a cell chosen on the map. Returns null on success, or why not. */
    public static @Nullable String pay(ServerPlayer p, CellPos cell) {
        if (Claims.session() == null) return "Claims only work in a Dominion world.";
        BlockPos table = OPENED.get(p.getUUID());
        boolean here = cell.equals(Claims.cellAt(p.blockPosition()));
        boolean near = atTable(p, table);
        if (!here && !near) return "Stand at a claim table to pay for land on its map, or stand in the cell itself.";
        String problem = Claims.pay(p, cell, near ? storage(p, table) : List.of());
        if (problem == null) deliverDeed(p, near ? table : null, Claims.lastDeed.copy());
        return problem;
    }

    /** The new deed goes in the table's deed slot when bought at a table with the slot free, else to the buyer. */
    static void deliverDeed(ServerPlayer p, @Nullable BlockPos table, net.minecraft.world.item.ItemStack deed) {
        if (table != null && ClaimTableBlockEntity.at(p.level(), table) instanceof ClaimTableBlockEntity be && be.offer(deed)) {
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("The deed is in the claim table's deed slot. Take it out and keep it safe: whoever holds and uses it owns the cell.")
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
            return;
        }
        Deeds.give(p, deed);
    }

    /** How far from the table its storage reaches: chests and barrels this close count toward a price. */
    public static final int STORAGE_REACH = 4;

    /**
     * Containers within STORAGE_REACH blocks of the table that stand in the player's own land: chests, barrels
     * and the like. Tribute is taken from the player's inventory first, then from these, so a big price can be
     * stockpiled beside the table instead of carried.
     */
    public static List<net.minecraft.world.Container> storage(ServerPlayer p, @Nullable BlockPos table) {
        List<net.minecraft.world.Container> out = new ArrayList<>();
        if (table == null || !atTable(p, table)) return out;
        for (BlockPos at : BlockPos.betweenClosed(table.offset(-STORAGE_REACH, -2, -STORAGE_REACH), table.offset(STORAGE_REACH, 2, STORAGE_REACH))) {
            if (!p.getUUID().equals(Claims.owner(Claims.cellAt(at)))) continue;
            if (p.level().getBlockEntity(at) instanceof net.minecraft.world.Container c
                    && !(c instanceof net.minecraft.world.level.block.entity.HopperBlockEntity)) out.add(c);
        }
        return out;
    }

    /** The screen's Pay button: pay, tell the player, and send a fresh map. */
    static void onPay(ServerPlayer p, ClaimPayPayload msg) {
        CellPos cell = new CellPos(msg.cellX(), msg.cellZ());
        String problem = pay(p, cell);
        String note;
        if (problem == null) {
            int owned = Claims.session().state().map().cellsOf(p.getUUID()).size();
            note = "Claimed cell " + cell.x() + ", " + cell.z() + ". You own " + owned + " cells.";
            p.sendSystemMessage(Component.literal(note).withStyle(net.minecraft.ChatFormatting.GREEN));
            note = "§a" + note;
        } else {
            p.sendSystemMessage(Component.literal(problem).withStyle(net.minecraft.ChatFormatting.RED));
            note = "§c" + problem;
        }
        BlockPos table = OPENED.get(p.getUUID());
        CellPos centre = atTable(p, table) ? Claims.cellAt(table) : Claims.cellAt(p.blockPosition());
        send(p, view(p, centre, table, cell, note));
    }

    /** How far from the world's centre the map may pan, in cells: past any continent. */
    static final int PAN_LIMIT = 256;

    /** The screen's arrows: the same map, centred elsewhere. */
    /** The Deed tray button: open the tray of the table the player has open, if they're still at it. */
    static void onTray(ServerPlayer p) {
        openTray(p, OPENED.get(p.getUUID()));
    }

    /** Opens a table's deed tray for someone who may use it: anyone on unclaimed land, else the owner or a Trust ally. */
    public static void openTray(ServerPlayer p, @Nullable BlockPos table) {
        if (!atTable(p, table) || !(ClaimTableBlockEntity.at(p.level(), table) instanceof ClaimTableBlockEntity be)) {
            p.sendSystemMessage(Component.literal("Stand at the claim table to open its deed tray.").withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }
        var owner = io.github.alexlacy.dominion.Territory.ownerAt(table);
        if (owner.isPresent() && !io.github.alexlacy.dominion.Territory.allowed(owner.get(), p, io.github.alexlacy.dominion.core.Treaty.Tier.TRUST)) {
            p.sendSystemMessage(Component.literal("This table's deed tray belongs to " + Claims.nameOf(owner.get()) + ".").withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }
        be.openTray(p);
    }

    static void onView(ServerPlayer p, ClaimViewPayload msg) {
        if (Claims.session() == null) return;
        CellPos centre = new CellPos(Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, msg.centreX())), Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, msg.centreZ())));
        BlockPos table = OPENED.get(p.getUUID());
        send(p, view(p, centre, atTable(p, table) ? table : null, new CellPos(msg.selX(), msg.selZ()), ""));
    }


}
