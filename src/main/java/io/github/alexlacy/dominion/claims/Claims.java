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

    /** Minimum cells from a new start or outpost to anyone else's land: the world's base times foundingGapScale. */
    public static int foundingGap() {
        Session s = requireSession();
        return Math.max(1, (int) Math.round(s.layout().foundingGapCells() * io.github.alexlacy.dominion.DominionConfig.FOUNDING_GAP_SCALE.getAsDouble()));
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
        ClaimQuote quotes = new ClaimQuote(survey, economy(), new ClaimPricing(PriceConfig.defaults()), overworld.getSeed());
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
            case TOO_CLOSE -> "Too close to someone else's land. Found at least " + foundingGap() * s.layout().cellBlocks()
                    + " blocks from any claim.";
            default -> "Can't found here: " + r;
        };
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
        s.state().setDirty();
        lastDeed = Deeds.mint(cell);
        if (q.slots().stream().anyMatch(TributePicker.Slot::foreign)) io.github.alexlacy.dominion.score.VictoryPoints.award(player, "foreign_goods");
        io.github.alexlacy.dominion.log.PlaytestLog.claim(player, "claim", cell.x(), cell.z(), q.claimNumber(), q.vp(),
                String.join(" + ", q.slots().stream().map(sl -> sl.qty() + " " + shortName(sl.item())).toList()));
        return null;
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
