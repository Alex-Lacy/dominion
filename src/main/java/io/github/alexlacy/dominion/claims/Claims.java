package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimLayout;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.ClaimPricing;
import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.PriceConfig;
import io.github.alexlacy.dominion.core.TributePicker;
import io.github.alexlacy.dominion.planner.ClaimQuote;
import io.github.alexlacy.dominion.planner.ClaimSurvey;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.worldgen.ActivePlan;
import io.github.alexlacy.dominion.worldgen.DominionBiomeSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Claims in a running Dominion world: founding, quoting and paying for cells. The rules and prices live in
 * core/ and planner/ (unit-tested); this class connects them to players, inventories and the saved state.
 */
public final class Claims {
    private static @Nullable Economy economy;
    private static @Nullable Session session;

    /** What a Dominion world's claims need while the server runs. */
    public record Session(ClaimState state, ClaimSurvey survey, ClaimQuote quotes, long seed) {
        public ClaimLayout layout() {
            return survey.layout();
        }
    }

    private Claims() {}

    public static Economy economy() {
        if (economy == null) {
            try (InputStream in = Claims.class.getResourceAsStream("/data/dominion/economy/economy.txt")) {
                if (in == null) throw new IllegalStateException("economy.txt missing from the mod jar");
                economy = Economy.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return economy;
    }

    /**
     * The economy for this world: ore tributes only from biomes that hold a placed vein of that ore. An ore this world
     * has no veins of (switched off when it was made, or tin without a tin mod) leaves every tribute.
     */
    public static Economy worldEconomy(ContinentPlan plan) {
        java.util.Map<String, java.util.List<String>> veins = new java.util.LinkedHashMap<>();
        for (io.github.alexlacy.dominion.planner.VeinSpec v : plan.config().veins()) veins.put(v.name(), plan.veinBiomes(v.name()));
        var dataGoods = io.github.alexlacy.dominion.scarcity.GrowthRules.scarcity().veinGoods();
        // Tin goods under another tin mod's ids; and no tribute asks for an item that isn't in the game.
        var aliases = io.github.alexlacy.dominion.worldgen.TinItems.aliases();
        java.util.Map<String, java.util.List<String>> goods = new java.util.LinkedHashMap<>();
        dataGoods.forEach((ore, items) -> goods.put(ore, items.stream().map(i -> aliases.getOrDefault(i, i))
                .filter(i -> BuiltInRegistries.ITEM.containsKey(Identifier.parse(i))).toList()));
        return economy().withAliases(aliases).forWorld(veins, goods);
    }

    /**
     * How far (Chebyshev, in cells) a new start's centre must be from anyone else's land: more than this. The
     * founding block reaches one cell out from its centre, so foundingGapCells of wilderness between needs gap + 1.
     */
    public static int foundingGap() {
        Session s = requireSession();
        int between = io.github.alexlacy.dominion.DominionConfig.FOUNDING_GAP.getAsInt();
        return between > 0 ? between + 1 : Math.max(1, s.layout().foundingGapCells());
    }

    /** The current session, or null outside a Dominion world. */
    public static @Nullable Session session() {
        return session;
    }

    /** Called when the server has started: binds the saved claims and, the first time, picks the world's layout. */
    public static void start(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        ContinentPlan plan = ActivePlan.get();
        if (plan == null || !(overworld.getChunkSource().getGenerator().getBiomeSource() instanceof DominionBiomeSource source)) {
            session = null;
            return;
        }
        ClaimState state = overworld.getDataStorage().computeIfAbsent(ClaimState.TYPE);
        ClaimSurvey survey;
        if (state.layout() == null) {
            survey = ClaimSurvey.create(plan, source.players());
            state.setLayout(survey.layout());
        } else {
            survey = ClaimSurvey.withLayout(plan, state.layout());
        }
        ClaimLayout l = survey.layout();
        ClaimQuote quotes = new ClaimQuote(survey, worldEconomy(plan), new ClaimPricing(PriceConfig.defaults()), overworld.getSeed(),
                io.github.alexlacy.dominion.scarcity.GrowthRules.scarcity());
        quotes.setScale(() -> io.github.alexlacy.dominion.DominionConfig.CLAIM_PRICE_SCALE.getAsDouble());
        quotes.setDiscount(Villagers::factor);
        quotes.setOpenSea(() -> io.github.alexlacy.dominion.DominionConfig.OPEN_SEA_CLAIMS.getAsBoolean());
        session = new Session(state, survey, quotes, overworld.getSeed());
        Territory.bind(state.map(), l.grid());
        Dominion.LOGGER.info("Dominion protection: claims {}, wilderness rules {} (config/dominion-synced.toml: claimProtection, wildernessRules)",
                io.github.alexlacy.dominion.DominionConfig.ENFORCE_PROTECTION.getAsBoolean() ? "ON" : "OFF",
                io.github.alexlacy.dominion.DominionConfig.WILDERNESS_RULES.getAsBoolean() ? "ON" : "OFF");
        Dominion.LOGGER.info("Dominion claims: cells {} x {} chunks, {} claimable, fair share {} for {} players, founding gap {} cells, base price {} VP, {} cells claimed",
                l.cellChunks(), l.cellChunks(), l.claimableCells(), Math.round(l.fairShare()), l.players(), l.foundingGapCells(),
                String.format("%.2f", session.quotes().p0()), state.map().all().size());
    }

    public static void stop() {
        session = null;
        Territory.unbind();
    }

    /** What changed this price, e.g. " (infill 20% off, villagers 7% off)", or "" when nothing did. */
    public static String priceNotes(ClaimQuote.Quote q) {
        PriceConfig pc = PriceConfig.defaults();
        List<String> notes = new ArrayList<>();
        switch (q.shape()) {
            case INFILL -> notes.add("infill " + Math.round((1 - pc.infillDiscount()) * 100) + "% off");
            case FINGER -> notes.add("narrow spur " + Math.round((pc.fingerSurcharge() - 1) * 100) + "% more");
            case PLAIN -> { }
        }
        if (q.villagerOff() > 0.0005) notes.add("villagers next door " + Math.round(q.villagerOff() * 100) + "% off");
        return notes.isEmpty() ? "" : " (" + String.join(", ", notes) + ")";
    }

    /**
     * A founding block centred here would hold two or more ore veins' centres. New worlds space their veins so this
     * never happens; the smoke test checks it, and older worlds may still have such spots (founding is allowed).
     */
    public static boolean tooRich(CellPos centre) {
        Session s = session;
        if (s == null) return false;
        int cb = s.layout().cellBlocks();
        return io.github.alexlacy.dominion.scarcity.GrowthRules.veinCentresWithin((centre.x() - 1.0) * cb, (centre.z() - 1.0) * cb,
                (centre.x() + 2.0) * cb - 1, (centre.z() + 2.0) * cb - 1) >= 2;
    }

    public static CellPos cellAt(BlockPos pos) {
        return Territory.grid().cellOfBlock(pos.getX(), pos.getZ());
    }

    /** Places a Founding Stone for the player at pos. Returns null on success, or why not. */
    public static @Nullable String found(ServerPlayer player, BlockPos pos) {
        Session s = session;
        if (s == null) return "Founding Stones only work in a Dominion world.";
        if (player.level().dimension() != Level.OVERWORLD) return "Found your territory in the overworld.";
        CellPos cell = cellAt(pos);
        ClaimSurvey.CellInfo info = s.survey().cell(cell);
        if (!info.claimable() || info.landShare() < 0.5) return "Found your territory on land, not at sea.";
        ClaimMap.Result r = s.state().map().found(player.getUUID(), cell, foundingGap());
        return switch (r) {
            case OK -> {
                s.state().anchor(cell, player.getUUID(), true, null, System.currentTimeMillis());
                s.state().colour(player.getUUID());
                s.state().setName(player.getUUID(), player.getName().getString());
                s.state().setDirty();
                io.github.alexlacy.dominion.log.PlaytestLog.claim(player, "found", cell.x(), cell.z(), 0, 0, "Founding Stone");
                yield null;
            }
            case ALREADY_FOUNDED -> "You already have a territory.";
            case TOO_CLOSE -> "Too close to someone else's land: leave " + (foundingGap() - 1) + " cells (" + (foundingGap() - 1) * s.layout().cellBlocks()
                    + " blocks) of wilderness between your 3 x 3 start and their land.";
            default -> "Can't found here: " + r;
        };
    }

    /**
     * The scouting line shown while a homeless player holds their Founding Stone: whether they may found here, and
     * how far and which way the nearest territory is.
     */
    public static @Nullable String scoutHint(ServerPlayer player) {
        Session s = session;
        if (s == null || player.level().dimension() != Level.OVERWORLD) return null;
        CellPos here = cellAt(player.blockPosition());
        int gap = foundingGap(), side = s.layout().cellBlocks();
        CellPos best = null;
        UUID bestOwner = null;
        long bestD = Long.MAX_VALUE;
        for (var e : s.state().map().all().entrySet()) {
            long d = e.getKey().chebyshevDistance(here);
            if (d < bestD) {
                bestD = d;
                best = e.getKey();
                bestOwner = e.getValue();
            }
        }
        ClaimSurvey.CellInfo info = s.survey().cell(here);
        boolean land = info.claimable() && info.landShare() >= 0.5;
        if (best == null) return land ? "You can found here. No one has founded a territory yet." : "At sea: found on land.";
        double cx = (best.x() + 0.5) * side, cz = (best.z() + 0.5) * side;
        double dx = cx - player.getX(), dz = cz - player.getZ();
        int blocks = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        String dir = compass(dx, dz);
        String who = nameOf(bestOwner);
        if (bestD <= gap) {
            long more = (gap + 1 - bestD) * side;
            return "Too close to found: " + who + "'s land is " + blocks + " blocks " + dir + ". Go about " + more + " blocks further away.";
        }
        return (land ? "You can found here. " : "At sea: found on land. ") + "Nearest: " + who + "'s land, " + blocks + " blocks " + dir + ".";
    }

    static String compass(double dx, double dz) {
        String[] names = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        double a = Math.toDegrees(Math.atan2(dz, dx)); // 0 = east, 90 = south (z grows south)
        int i = (int) Math.floorMod(Math.round(a / 45.0), 8);
        return names[i];
    }

    /**
     * An operator's reset of a player's territory (for testing, or a start founded in the wrong place): all their
     * land, however much, goes back to the wild, their altars go, and a new Founding Stone comes back. No limit.
     * Null on success, or why not.
     */
    public static @Nullable String refound(ServerPlayer player) {
        Session s = session;
        if (s == null) return "Claims only work in a Dominion world.";
        UUID me = player.getUUID();
        String who = player.getName().getString();
        var cells = s.state().map().cellsOf(me);
        if (cells.isEmpty()) return who + " hasn't founded a territory yet.";
        var level = player.level().getServer().overworld();
        for (var a : s.state().anchors()) {
            if (!a.owner.equals(me) || a.altar == null) continue;
            // The home altar goes (a new Founding Stone comes back below). An outpost's altar goes too, and its
            // Outpost Stone comes back: left standing in the wilderness, anyone could mine it for the stone.
            if (level.getBlockState(a.altar).is(a.home ? ClaimEvents.FOUNDING_ALTAR.get() : ClaimEvents.OUTPOST_ALTAR.get())) {
                level.setBlock(a.altar, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                if (!a.home) Deeds.give(player, new ItemStack(ClaimEvents.OUTPOST_STONE.get()));
            }
        }
        for (CellPos c : cells) {
            s.state().forgetCore(c);
            // Their deeds are void: a deed left live would take the cell from whoever founds or buys there next.
            s.state().voidDeed(c);
        }
        s.state().map().releaseAll(me);
        s.state().map().setBought(me, 0); // a fresh start prices from scratch
        s.state().markRefounded(me);
        s.state().setDirty();
        io.github.alexlacy.dominion.log.PlaytestLog.claim(player, "refound", 0, 0, 0, 0, "land reset by an operator (" + cells.size() + " cells)");
        ClaimEvents.giveStoneIfHomeless(player, false);
        return null;
    }

    /** Why an outpost (a second start, from a crafted Outpost Stone) can't go at pos, or null if it can. */
    public static @Nullable String outpostProblem(ServerPlayer player, BlockPos pos) {
        Session s = session;
        if (s == null) return "Outpost Stones only work in a Dominion world.";
        if (player.level().dimension() != Level.OVERWORLD) return "Found your outpost in the overworld.";
        if (s.state().map().cellsOf(player.getUUID()).isEmpty()) return "Found your first territory with the Founding Stone before an outpost.";
        CellPos cell = cellAt(pos);
        ClaimSurvey.CellInfo info = s.survey().cell(cell);
        if (!info.claimable() || info.landShare() < 0.5) return "Found your outpost on land, not at sea.";
        ClaimMap.Result r = s.state().map().checkOutpost(player.getUUID(), cell, foundingGap());
        if (r == ClaimMap.Result.TOO_CLOSE) return "Too close to someone else's land. An outpost needs " + foundingGap() * s.layout().cellBlocks()
                + " blocks from any other territory.";
        return r == ClaimMap.Result.OK ? null : why(r);
    }

    /** Founds an outpost at pos: that one cell. Null on success, or why not. The stone is the price. */
    public static @Nullable String foundOutpost(ServerPlayer player, BlockPos pos) {
        String problem = outpostProblem(player, pos);
        if (problem != null) return problem;
        Session s = requireSession();
        CellPos cell = cellAt(pos);
        s.state().map().foundOutpost(player.getUUID(), cell, foundingGap());
        s.state().anchor(cell, player.getUUID(), false, null, System.currentTimeMillis());
        s.state().setDirty();
        io.github.alexlacy.dominion.score.VictoryPoints.award(player, "far_holdings");
        io.github.alexlacy.dominion.log.PlaytestLog.claim(player, "outpost", cell.x(), cell.z(), s.state().map().cellsOf(player.getUUID()).size(), 0,
                "outpost stone");
        return null;
    }

    public static ClaimQuote.Quote quote(ServerPlayer player, CellPos cell) {
        Session s = requireSession();
        return s.quotes().quote(s.state().map(), player.getUUID(), cell);
    }

    /** Items the player still needs for a quote: empty when they can pay. */
    public static List<String> missing(Inventory inv, ClaimQuote.Quote q) {
        return missing(inv, q, List.of());
    }

    /** As missing(inv, q), also counting what's in storage (containers beside a claim table). */
    public static List<String> missing(Inventory inv, ClaimQuote.Quote q, List<? extends net.minecraft.world.Container> storage) {
        List<String> out = new ArrayList<>();
        for (TributePicker.Slot slot : q.slots()) {
            Item it = item(slot.item());
            int have = count(inv, it);
            for (var c : storage) have += count(c, it);
            if (have < slot.qty()) out.add((slot.qty() - have) + " " + shortName(slot.item()));
        }
        return out;
    }

    /** The deed minted by the last successful pay(), for the caller to hand over (table slot or inventory). */
    public static net.minecraft.world.item.ItemStack lastDeed = net.minecraft.world.item.ItemStack.EMPTY;

    /** Takes the price and claims the cell. Returns null on success, or why not. */
    public static @Nullable String pay(ServerPlayer player, CellPos cell) {
        return pay(player, cell, List.of());
    }

    /** Takes the price, from the player's inventory first and then from storage, and claims the cell. */
    public static @Nullable String pay(ServerPlayer player, CellPos cell, List<? extends net.minecraft.world.Container> storage) {
        Session s = requireSession();
        ClaimQuote.Quote q = quote(player, cell);
        if (!q.ok()) return why(q.check());
        Inventory inv = player.getInventory();
        List<String> missing = missing(inv, q, storage);
        if (!missing.isEmpty()) return "Still needed: " + String.join(", ", missing) + ".";
        for (TributePicker.Slot slot : q.slots()) {
            Item it = item(slot.item());
            int left = slot.qty() - take(inv, it, slot.qty());
            for (var c : storage) {
                if (left <= 0) break;
                left -= take(c, it, left);
            }
        }
        s.state().map().claim(player.getUUID(), cell);
        s.state().map().recordPurchase(player.getUUID());
        s.state().setDirty();
        lastDeed = Deeds.mint(cell);
        if (q.slots().stream().anyMatch(TributePicker.Slot::foreign)) io.github.alexlacy.dominion.score.VictoryPoints.award(player, "foreign_goods");
        io.github.alexlacy.dominion.log.PlaytestLog.claim(player, "claim", cell.x(), cell.z(), q.claimNumber(), q.vp(),
                String.join(" + ", q.slots().stream().map(sl -> sl.qty() + " " + shortName(sl.item())).toList()));
        return null;
    }


    /** Players who were shown their offering and when (game time), so a second click on the altar within a short while pays it. */
    private static final java.util.Map<UUID, Long> offeringShown = new java.util.HashMap<>();
    private static final long OFFERING_CONFIRM_TICKS = 300;

    /**
     * The altar offering, as text: what it asks and what the player still lacks. With confirm (a click on the
     * altar), a second call within 15 seconds, holding everything, takes the goods and records it.
     * Null if offerings don't apply here (not a Dominion world, switched off, or victory points off).
     */
    public static @Nullable String offering(ServerPlayer player, boolean confirm) {
        Session s = session;
        int days = io.github.alexlacy.dominion.DominionConfig.OFFERING_DAYS.getAsInt();
        var tally = io.github.alexlacy.dominion.score.VictoryPoints.offerings(player.getUUID());
        if (s == null || days <= 0 || tally == null) return null;
        if (s.state().map().cellsOf(player.getUUID()).isEmpty()) return "Found a territory first: offerings are made at your Founding Altar.";
        long now = System.currentTimeMillis();
        long period = io.github.alexlacy.dominion.core.Offerings.period(now, days);
        int per = io.github.alexlacy.dominion.DominionConfig.OFFERINGS_PER_POINT.getAsInt();
        if (!tally.due(period)) {
            int left = io.github.alexlacy.dominion.core.Offerings.daysUntilNext(now, days);
            return "Your offering is made (" + tally.made() + " so far, 1 VP for every " + per + "). The next opens in " + left + (left == 1 ? " day." : " days.");
        }
        ClaimQuote.Quote q = s.quotes().offering(s.state().map(), player.getUUID(), tally.made(), period);
        String asks = String.join(", ", q.slots().stream().map(sl -> sl.qty() + " " + shortName(sl.item()) + (sl.foreign() ? " (from another player's land)" : "")).toList());
        String head = io.github.alexlacy.dominion.core.Offerings.name(days) + ": " + asks + ". ";
        List<String> missing = missing(player.getInventory(), q);
        if (!missing.isEmpty()) {
            offeringShown.remove(player.getUUID());
            return head + "Still needed: " + String.join(", ", missing) + ". Every " + per + " offerings make 1 VP; you have made " + tally.made() + ".";
        }
        if (!confirm) return head + "You hold all of it: right-click your Founding Altar to give it.";
        long tick = player.level().getGameTime();
        Long shown = offeringShown.get(player.getUUID());
        if (shown == null || tick - shown > OFFERING_CONFIRM_TICKS || tick < shown) {
            offeringShown.put(player.getUUID(), tick);
            return head + "You hold all of it: right-click your Founding Altar again to give it.";
        }
        offeringShown.remove(player.getUUID());
        for (TributePicker.Slot slot : q.slots()) take(player.getInventory(), item(slot.item()), slot.qty());
        if (q.slots().stream().anyMatch(TributePicker.Slot::foreign)) io.github.alexlacy.dominion.score.VictoryPoints.award(player, "foreign_goods");
        io.github.alexlacy.dominion.score.VictoryPoints.offered(player, period);
        io.github.alexlacy.dominion.log.PlaytestLog.claim(player, "offering", 0, 0, tally.made() + 1, q.vp(),
                String.join(" + ", q.slots().stream().map(sl -> sl.qty() + " " + shortName(sl.item())).toList()));
        int made = tally.made() + 1, toGo = per - made % per;
        return "The altar takes your offering. " + made + " made" + (made % per == 0 ? ": a victory point is yours." : ", " + toGo + " more for a VP.");
    }

    /** Does the cell lie over a stronghold's End portal room? Whoever claims it controls the way to the End. */
    public static boolean overStronghold(net.minecraft.world.level.Level level, CellPos cell) {
        int cb = requireSession().layout().cellBlocks();
        int minX = cell.x() * cb, minZ = cell.z() * cb, maxX = minX + cb - 1, maxZ = minZ + cb - 1;
        for (var box : strongholdRooms(level)) {
            if (box.minX() <= maxX && box.maxX() >= minX && box.minZ() <= maxZ && box.maxZ() >= minZ) return true;
        }
        return false;
    }

    /** The End portal rooms of the world's strongholds (each inflated a little), or none outside the overworld. */
    public static List<net.minecraft.world.level.levelgen.structure.BoundingBox> strongholdRooms(net.minecraft.world.level.Level level) {
        List<net.minecraft.world.level.levelgen.structure.BoundingBox> out = new ArrayList<>();
        if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return out;
        for (var site : io.github.alexlacy.dominion.worldgen.StrongholdSites.sites(sl)) {
            var box = io.github.alexlacy.dominion.worldgen.StrongholdSites.portalRoom(sl, site);
            if (!io.github.alexlacy.dominion.worldgen.StrongholdSites.isNone(box)) out.add(box);
        }
        return out;
    }

    public static String why(ClaimMap.Result r) {
        return switch (r) {
            case OK -> "OK";
            case ALREADY_CLAIMED -> "That cell is already claimed.";
            case NOT_CONTIGUOUS -> "New land must share an edge with land you own.";
            case NOT_FOUNDED -> "Place your Founding Stone first.";
            case NOT_CLAIMABLE -> "That cell is open sea and can't be claimed.";
            case TOO_CLOSE -> "Too close to another territory.";
            case ALREADY_FOUNDED -> "You already have a territory.";
            case OWN_LAND -> "That's next to your own land: claim it cell by cell instead.";
        };
    }

    public static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
    }

    public static String shortName(String id) {
        return id.replace("minecraft:", "").replace('_', ' ');
    }

    public static int count(net.minecraft.world.Container inv, Item item) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.getItem() == item) n += st.getCount();
        }
        return n;
    }

    /** Takes up to qty of item; returns how many it took. */
    static int take(net.minecraft.world.Container inv, Item item, int qty) {
        int took = 0;
        for (int i = 0; i < inv.getContainerSize() && took < qty; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.getItem() == item) {
                int t = Math.min(qty - took, st.getCount());
                st.shrink(t);
                took += t;
            }
        }
        if (took > 0) inv.setChanged();
        return took;
    }

    static Session requireSession() {
        Session s = session;
        if (s == null) throw new IllegalStateException("not a Dominion world");
        return s;
    }

    /** A player's name for maps and messages, even when they're offline. */
    public static String nameOf(UUID id) {
        Session s = session;
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(id);
        if (online != null) return online.getName().getString();
        String known = s == null ? null : s.state().name(id);
        return known != null ? known : "another player";
    }

    public static UUID owner(CellPos cell) {
        Session s = session;
        return s == null ? null : s.state().map().owner(cell).orElse(null);
    }
}
