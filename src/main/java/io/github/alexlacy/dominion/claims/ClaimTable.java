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
    /** Cells shown each way from the table's cell: a 15 x 15 map until the player zooms. */
    public static final int RADIUS = 7;
    /** The zoom levels, cells each way: 9 x 9 up to 27 x 27. */
    public static final int[] ZOOMS = {4, 7, 10, 13};
    /** Each player's zoom (cells each way), kept while the server runs. */
    private static final Map<UUID, Integer> ZOOM = new HashMap<>();

    /** The nearest zoom level to what the client asked for. */
    static int zoomLevel(int asked) {
        int best = RADIUS;
        for (int z : ZOOMS) if (Math.abs(z - asked) < Math.abs(best - asked)) best = z;
        return best;
    }

    static int radius(ServerPlayer p) {
        return ZOOM.getOrDefault(p.getUUID(), RADIUS);
    }

    /** Has this player yet to found their territory? Until they do, every map they open is the start map. */
    static boolean unfounded(ServerPlayer p) {
        var s = Claims.session();
        return s != null && s.state().map().cellsOf(p.getUUID()).isEmpty();
    }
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
        if (unfounded(p)) {
            openStart(p);
            return;
        }
        OPENED.put(p.getUUID(), table.immutable());
        PICKING.remove(p.getUUID());
        CellPos here = Claims.cellAt(p.blockPosition());
        send(p, view(p, Claims.cellAt(table), table, here, ""));
    }

    /** /claim map: the map around the player, paying only for the cell they stand in. */
    public static void openHere(ServerPlayer p) {
        if (unfounded(p)) {
            openStart(p);
            return;
        }
        OPENED.remove(p.getUUID());
        PICKING.remove(p.getUUID());
        CellPos here = Claims.cellAt(p.blockPosition());
        send(p, view(p, here, null, here, ""));
    }

    static void send(ServerPlayer p, ClaimMapPayload map) {
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer) return;
        PacketDistributor.sendToPlayer(p, map);
    }

    /** What grows, breeds and lies under each land cell: fixed for the life of the world, so worked out once per cell. */
    private static final Map<CellPos, String> PLACES = new HashMap<>();

    /** Whether an ore vein runs under each cell, worked out once per cell (the start map asks for hundreds at a time). */
    private static final Map<CellPos, Boolean> VEINS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Cells this close to the guaranteed ancient city's site (its middle) carry the start map's city mark. */
    static final int CITY_MARK_RADIUS = 48;

    /** Whether the guaranteed ancient city's middle lies in or near a cell. Natural cities aren't marked. */
    static boolean hasCity(CellPos c, int cb) {
        var plan = io.github.alexlacy.dominion.worldgen.ActivePlan.get();
        int[] site = plan == null ? null : plan.ancientCity();
        if (site == null) return false;
        double x0 = (double) c.x() * cb, z0 = (double) c.z() * cb, x1 = (c.x() + 1.0) * cb - 1, z1 = (c.z() + 1.0) * cb - 1;
        double dx = Math.max(0, Math.max(x0 - site[0], site[0] - x1)), dz = Math.max(0, Math.max(z0 - site[1], site[1] - z1));
        return dx * dx + dz * dz <= (double) CITY_MARK_RADIUS * CITY_MARK_RADIUS;
    }

    static boolean hasVein(CellPos c, int cb) {
        return VEINS.computeIfAbsent(c, k -> !io.github.alexlacy.dominion.scarcity.GrowthRules.veinsWithin((double) k.x() * cb, (double) k.z() * cb,
                (k.x() + 1.0) * cb - 1, (k.z() + 1.0) * cb - 1).isEmpty());
    }

    static @Nullable String place(ServerPlayer p, CellPos c, io.github.alexlacy.dominion.planner.ClaimSurvey.CellInfo info, int cb) {
        if (p.level().dimension() != Level.OVERWORLD) return null;
        java.util.function.Function<CellPos, String> describe = k -> {
            String d = io.github.alexlacy.dominion.scarcity.GrowthRules.describeCell(p.level(), info.biomes(),
                    (double) c.x() * cb, (double) c.z() * cb, (c.x() + 1.0) * cb - 1, (c.z() + 1.0) * cb - 1);
            return d == null ? "" : d;
        };
        // Cells with no land in them (far sea, past the border) aren't kept: there's no end of those to pan across.
        String d = info.biomes().isEmpty() ? describe.apply(c) : PLACES.computeIfAbsent(c, describe);
        return d.isEmpty() ? null : d;
    }

    /** A player left: drop what was kept for their map. */
    public static void forget(UUID player) {
        ZOOM.remove(player);
        OPENED.remove(player);
        PICKING.remove(player);
        LAST_VIEW.remove(player);
        PENDING_VIEW.remove(player);
    }

    public static void clear() {
        PLACES.clear();
        VEINS.clear();
        ZOOM.clear();
        OPENED.clear();
        PICKING.clear();
        LAST_VIEW.clear();
        PENDING_VIEW.clear();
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
        int radius = radius(p);
        // Worked out once for the whole map, not once per cell: the player's land and the storage beside the table.
        ClaimQuote.Quoter quoter = s.quotes().forPlayer(map, me);
        List<net.minecraft.world.Container> stores = storage(p, table);
        List<ClaimMapPayload.Cell> cells = new ArrayList<>();
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                CellPos c = new CellPos(centre.x() + dx, centre.z() + dz);
                var info = s.survey().cell(c);
                String biome = mix(info) + (info.coastal() ? ", coast" : "");
                UUID owner = map.owner(c).orElse(null);
                byte kind;
                String detail;
                String price = "", need = "";
                if (owner != null) {
                    kind = owner.equals(me) ? ClaimMapPayload.MINE : ClaimMapPayload.OTHER;
                    // The panel's heading already says whose it is ("Yours", "Ann's land"): no second line saying the same.
                    detail = owner.equals(me) ? "" : "§7Their colour: " + io.github.alexlacy.dominion.core.PlayerColours.name(s.state().colour(owner)) + ".";
                } else if (!info.claimable() && !s.quotes().openSea()) {
                    kind = ClaimMapPayload.SEA;
                    detail = "§9Open sea can't be claimed.";
                } else {
                    ClaimMap.Result r = map.check(me, c);
                    ClaimQuote.Quote q = r == ClaimMap.Result.OK ? quoter.quote(c) : null;
                    if ((q == null || !q.ok()) && !info.claimable()) {
                        // Open sea out of reach: still drawn as sea.
                        kind = ClaimMapPayload.SEA;
                        detail = "§9Open sea. Claim it cell by cell out from your own land.";
                    } else if (q == null || !q.ok()) {
                        kind = ClaimMapPayload.WILD;
                        detail = "§7" + Claims.why(q == null ? r : q.check());
                    } else {
                        kind = ClaimMapPayload.OPEN;
                        List<String> missing = Claims.missing(p.getInventory(), q, stores);
                        // The colour codes (§) are drawn by the screen; gold is the price, green/red what you have.
                        // The price and what's still needed go apart from the rest: the screen pins them by the Pay button.
                        String notes = Claims.priceNotes(q);
                        detail = "§7Your claim #" + q.claimNumber() + " (each claim costs a little more)."
                                + (notes.isBlank() ? "" : "\n§7Priced" + notes + ".");
                        price = ClaimCommands.items(q);
                        need = String.join(", ", missing);
                    }
                }
                // What grows and breeds there (and its ore), so nobody has to walk to each cell and type /claim.
                if (kind != ClaimMapPayload.SEA) {
                    String place = place(p, c, info, cb);
                    if (place != null) {
                        for (String line : place.split("\n")) detail += (detail.isEmpty() ? "" : "\n") + "§7" + line;
                    }
                }
                // Strongholds aren't marked: whoever owns the land finds out with eyes of ender, like everyone else.
                String ownerName = owner == null ? "" : Claims.nameOf(owner);
                int rgb = owner == null ? 0 : io.github.alexlacy.dominion.core.PlayerColours.rgb(s.state().colour(owner));
                cells.add(new ClaimMapPayload.Cell(kind, biome, detail, ownerName, rgb, false, io.github.alexlacy.dominion.core.BiomeColours.rgb(info.mainBiome()), price, need));
            }
        }
        return new ClaimMapPayload(centre.x(), centre.z(), radius, here.x(), here.z(), selected.x(), selected.z(),
                atTable(p, table), note, List.copyOf(cells), false);
    }

    // ----- the start map: a new player picks the cell they drop into -----

    /** Players whose start map is open (they haven't picked yet). */
    private static final java.util.Set<UUID> PICKING = new java.util.HashSet<>();

    /**
     * Opens the start map for a player who hasn't founded yet. Returns why not, or null. They may pick again
     * (and drop in again) until they found; only the map before their first drop marks the ore veins.
     */
    public static @Nullable String openStart(ServerPlayer p) {
        var s = Claims.session();
        if (s == null) return "Claims only work in a Dominion world.";
        if (!s.state().map().cellsOf(p.getUUID()).isEmpty()) return "You've already founded your territory.";
        PICKING.add(p.getUUID());
        OPENED.remove(p.getUUID());
        CellPos here = Claims.cellAt(p.blockPosition());
        send(p, startView(p, here, here));
        return null;
    }

    /**
     * The start map: everyone's land, where you may found (far enough from others), and which cells hold an ore
     * vein (not which ore: that's for digging, or the dowsing rod, to find out).
     */
    public static ClaimMapPayload startView(ServerPlayer p, CellPos centre, CellPos selected) {
        var s = Claims.session();
        ClaimMap map = s.state().map();
        int cb = s.layout().cellBlocks(), gap = Claims.foundingGap();
        // Ore veins are marked only before the first drop, so dropping in again and again can't scout them all.
        boolean showVeins = !s.state().hasStarted(p.getUUID());
        CellPos here = Claims.cellAt(p.blockPosition());
        int radius = radius(p);
        List<ClaimMapPayload.Cell> cells = new ArrayList<>();
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                CellPos c = new CellPos(centre.x() + dx, centre.z() + dz);
                var info = s.survey().cell(c);
                String biome = mix(info) + (info.coastal() ? ", coast" : "");
                UUID owner = map.owner(c).orElse(null);
                byte kind;
                String detail;
                boolean vein = false, city = false;
                if (owner != null) {
                    kind = ClaimMapPayload.OTHER;
                    detail = "§7" + Claims.nameOf(owner) + "'s land. You can't start here.";
                } else if (!info.claimable() || info.landShare() < 0.5) {
                    kind = ClaimMapPayload.SEA;
                    detail = "§9Sea. Pick a cell on land.";
                } else {
                    UUID near = null;
                    for (var e : map.all().entrySet()) {
                        if (e.getKey().chebyshevDistance(c) <= gap) {
                            near = e.getValue();
                            break;
                        }
                    }
                    kind = near == null ? ClaimMapPayload.OPEN : ClaimMapPayload.WILD;
                    detail = near != null ? "§7Too close to " + Claims.nameOf(near) + "'s land to found here; you can still start here and walk."
                            : "§aYou can found here.";
                    String place = place(p, c, info, cb);
                    if (place != null) {
                        for (String line : place.split("\n")) {
                            if (line.startsWith("Ore veins")) continue; // which ore stays a secret
                            detail += "\n§7" + line;
                        }
                    }
                    vein = showVeins && hasVein(c, cb);
                    if (vein) detail += "\n§bAn ore vein runs under this cell.";
                    city = showVeins && hasCity(c, cb);
                    if (city) detail += "\n§3An ancient city lies deep below (echo shards, for Outpost Stones).";
                }
                String ownerName = owner == null ? "" : Claims.nameOf(owner);
                int rgb = owner == null ? 0 : io.github.alexlacy.dominion.core.PlayerColours.rgb(s.state().colour(owner));
                cells.add(new ClaimMapPayload.Cell(kind, biome, detail, ownerName, rgb, vein, io.github.alexlacy.dominion.core.BiomeColours.rgb(info.mainBiome()), "", "", city));
            }
        }
        return new ClaimMapPayload(centre.x(), centre.z(), radius, here.x(), here.z(), selected.x(), selected.z(),
                false, showVeins ? "Pick where to start: you'll drop in from the sky with Slow Falling. Yellow + cells are far enough from others to found; \u25c6 marks an ore vein, \u25a3 the ancient city."
                        : "You haven't founded yet, so you can pick a cell and drop in again. Yellow + cells are far enough from others to found.", List.copyOf(cells), true);
    }

    /** The player picked a start cell: drop them in high above its centre with Slow Falling. */
    static @Nullable String start(ServerPlayer p, CellPos cell) {
        var s = Claims.session();
        if (s == null || !PICKING.contains(p.getUUID())) return "Your start map isn't open.";
        if (!s.state().map().cellsOf(p.getUUID()).isEmpty()) {
            PICKING.remove(p.getUUID());
            return "You've already founded your territory.";
        }
        if (p.level().dimension() != Level.OVERWORLD) return "Pick your start in the overworld.";
        // Nobody drops into someone else's land: start in the wilderness.
        if (s.state().map().owner(cell).isPresent()) return "That cell is someone's land. Pick one in the wilderness.";
        var info = s.survey().cell(cell);
        if (!info.claimable() || info.landShare() < 0.5) return "Pick a cell on land.";
        int cb = s.layout().cellBlocks();
        int x = cell.x() * cb + cb / 2, z = cell.z() * cb + cb / 2;
        var level = p.level().getServer().overworld();
        level.getChunk(x >> 4, z >> 4); // load it, so the height is real
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
        int y = Math.min(level.getMaxY() - 2, top + START_HEIGHT);
        PICKING.remove(p.getUUID());
        s.state().markStarted(p.getUUID());
        p.teleportTo(x + 0.5, y, z + 0.5);
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, START_FALL_SECONDS * 20, 0));
        p.sendSystemMessage(Component.literal("Dropping in over cell " + cell.x() + ", " + cell.z() + ". Slow Falling lasts " + START_FALL_SECONDS
                + " seconds. Look around on the way down; when you've found your spot, use the Founding Stone on the ground.").withStyle(net.minecraft.ChatFormatting.AQUA));
        return null;
    }

    static final int START_HEIGHT = 48, START_FALL_SECONDS = 60;

    /** Client messages: the inventory's map button, and a start pick. */
    static void onAction(ServerPlayer p, ClaimActionPayload msg) {
        if (Claims.session() == null) return;
        if (msg.action() == ClaimActionPayload.OPEN_MAP) {
            if (p.level().dimension() != Level.OVERWORLD) {
                p.sendOverlayMessage(Component.literal("The claims map only works in the overworld.").withStyle(net.minecraft.ChatFormatting.RED));
                return;
            }
            if (PICKING.contains(p.getUUID())) {
                CellPos here = Claims.cellAt(p.blockPosition());
                send(p, startView(p, here, here));
            } else {
                openHere(p);
            }
        } else if (msg.action() == ClaimActionPayload.START) {
            String why = start(p, new CellPos(msg.cellX(), msg.cellZ()));
            if (why != null) p.sendSystemMessage(Component.literal(why).withStyle(net.minecraft.ChatFormatting.RED));
        }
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

    /**
     * Pan and zoom requests are served at most once every VIEW_GAP_TICKS per player; one that comes sooner waits
     * (replacing any older waiting one), so the last pan is always answered but a flood of them costs nothing.
     */
    static final int VIEW_GAP_TICKS = 4;
    private static final Map<UUID, Integer> LAST_VIEW = new HashMap<>();
    private static final Map<UUID, ClaimViewPayload> PENDING_VIEW = new HashMap<>();

    static void onView(ServerPlayer p, ClaimViewPayload msg) {
        int now = p.level().getServer().getTickCount();
        Integer last = LAST_VIEW.get(p.getUUID());
        if (last != null && now - last >= 0 && now - last < VIEW_GAP_TICKS) {
            PENDING_VIEW.put(p.getUUID(), msg);
            return;
        }
        LAST_VIEW.put(p.getUUID(), now);
        serveView(p, msg);
    }

    /** Serves waiting pan and zoom requests once their gap has passed. Called every server tick. */
    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (PENDING_VIEW.isEmpty()) return;
        int now = server.getTickCount();
        PENDING_VIEW.entrySet().removeIf(e -> {
            Integer last = LAST_VIEW.get(e.getKey());
            if (last != null && now - last >= 0 && now - last < VIEW_GAP_TICKS) return false;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) {
                LAST_VIEW.put(e.getKey(), now);
                serveView(p, e.getValue());
            }
            return true;
        });
    }

    private static void serveView(ServerPlayer p, ClaimViewPayload msg) {
        if (Claims.session() == null) return;
        CellPos centre = new CellPos(Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, msg.centreX())), Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, msg.centreZ())));
        CellPos sel = new CellPos(msg.selX(), msg.selZ());
        ZOOM.put(p.getUUID(), zoomLevel(msg.radius()));
        if (PICKING.contains(p.getUUID())) {
            send(p, startView(p, centre, sel));
            return;
        }
        BlockPos table = OPENED.get(p.getUUID());
        send(p, view(p, centre, atTable(p, table) ? table : null, sel, ""));
    }


}
