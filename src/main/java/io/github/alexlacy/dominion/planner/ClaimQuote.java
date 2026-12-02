package io.github.alexlacy.dominion.planner;

import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.ClaimPricing;
import io.github.alexlacy.dominion.core.Economy;
import io.github.alexlacy.dominion.core.TributePicker;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The price of one claim for one player: the formula from the audit, the cell's value, infill, and the items.
 * Everything the claim command and the claim table show comes from here.
 */
public final class ClaimQuote {
    public record Quote(ClaimMap.Result check, int claimNumber, double vp, double cellValue, ClaimMap.Shape shape, List<TributePicker.Slot> slots, double villagerOff) {
        public boolean ok() {
            return check == ClaimMap.Result.OK;
        }
    }

    private final ClaimSurvey survey;
    private final Economy economy;
    private final ClaimPricing pricing;
    private final double p0;
    private final long worldSeed;
    private final io.github.alexlacy.dominion.core.Scarcity scarcity;
    private volatile java.util.function.DoubleSupplier scale = () -> 1.0;

    private volatile java.util.function.ToDoubleBiFunction<UUID, CellPos> discount = (u, c) -> 1.0;

    /** A per-player, per-cell multiplier on prices (villagers living next to the cell). */
    public void setDiscount(java.util.function.ToDoubleBiFunction<UUID, CellPos> discount) {
        this.discount = discount;
    }

    /** A multiplier on every price (the claimPriceScale setting). */
    /** Open sea (far from land): claimable like any cell when true; the layout and fair share still count only land and near sea. */
    private volatile java.util.function.BooleanSupplier openSea = () -> true;

    public void setOpenSea(java.util.function.BooleanSupplier openSea) {
        this.openSea = openSea;
    }

    public boolean openSea() {
        return openSea.getAsBoolean();
    }

    public void setScale(java.util.function.DoubleSupplier scale) {
        this.scale = scale;
    }

    /** Without a scarcity preset: the foreign part of a price may ask for any tribute item of a biome the player doesn't own. */
    public ClaimQuote(ClaimSurvey survey, Economy economy, ClaimPricing pricing, long worldSeed) {
        this(survey, economy, pricing, worldSeed, null);
    }

    /** With the scarcity preset, the foreign part of a price asks only for goods that take a trade (see {@link #foreignOffers}). */
    public ClaimQuote(ClaimSurvey survey, Economy economy, ClaimPricing pricing, long worldSeed, io.github.alexlacy.dominion.core.Scarcity scarcity) {
        this.scarcity = scarcity;
        this.survey = survey;
        this.economy = economy;
        this.pricing = pricing;
        this.p0 = pricing.calibrateP0(survey.layout().fairShare());
        this.worldSeed = worldSeed;
    }

    public double p0() {
        return p0;
    }

    public Quote quote(ClaimMap map, UUID player, CellPos cell) {
        return forPlayer(map, player).quote(cell);
    }

    /**
     * Prices cells for one player as their land stands now. What every quote for them shares (how many claims
     * they hold, their biomes, the foreign goods other players can supply them) is worked out once here, so a map of many open
     * cells costs one pass over their land instead of one per cell. Make a new one after any claim changes.
     */
    public Quoter forPlayer(ClaimMap map, UUID player) {
        return new Quoter(map, player, map.extraClaims(player), ownedMix(map, player), foreignOffers(map, player));
    }

    /**
     * The price of an altar offering: what the player's next claim would cost for an average cell, with the
     * same foreign share, so the altar keeps asking for other players' goods when there is no land left to buy.
     * Suppliers go on taking turns with each offering made, and the goods change with the period.
     *
     * @param made   offerings this player has made so far
     * @param period the period being offered for (see {@link io.github.alexlacy.dominion.core.Offerings#period})
     */
    public Quote offering(ClaimMap map, UUID player, int made, long period) {
        int n = map.extraClaims(player);
        double fair = survey.layout().fairShare();
        double vp = pricing.priceVp(n, fair, p0, 1.0, ClaimMap.Shape.PLAIN) * scale.getAsDouble();
        List<TributePicker.Slot> slots = new TributePicker(economy, pricing).pick(vp, n + 1, fair, ownedMix(map, player),
                foreignOffers(map, player, n + made), worldSeed ^ (0x9E3779B97F4A7C15L * (period + 1)), player.toString(), n);
        return new Quote(ClaimMap.Result.OK, n + 1, vp, 1.0, ClaimMap.Shape.PLAIN, slots, 0.0);
    }

    public final class Quoter {
        private final ClaimMap map;
        private final UUID player;
        private final int n;
        private final Map<String, Integer> mix;
        private final Map<String, List<String>> pool;

        private Quoter(ClaimMap map, UUID player, int n, Map<String, Integer> mix, Map<String, List<String>> pool) {
            this.map = map;
            this.player = player;
            this.n = n;
            this.mix = mix;
            this.pool = pool;
        }

        public Quote quote(CellPos cell) {
            ClaimMap.Result check = map.check(player, cell);
            if (check == ClaimMap.Result.OK && !survey.cell(cell).claimable() && !openSea.getAsBoolean()) check = ClaimMap.Result.NOT_CLAIMABLE;
            double fair = survey.layout().fairShare();
            double value = survey.cellValue(cell, economy);
            ClaimMap.Shape shape = map.shape(player, cell);
            double villagers = discount.applyAsDouble(player, cell);
            double vp = pricing.priceVp(n, fair, p0, value, shape) * scale.getAsDouble() * villagers;
            List<TributePicker.Slot> slots = new TributePicker(economy, pricing).pick(vp, n + 1, fair, mix, pool, worldSeed, player.toString(), n);
            return new Quote(check, n + 1, vp, pricing.clampValue(value), shape, slots, 1.0 - villagers);
        }
    }

    /** The player's cells by main biome. */
    public Map<String, Integer> ownedMix(ClaimMap map, UUID player) {
        Map<String, Integer> mix = new LinkedHashMap<>();
        for (CellPos c : map.cellsOf(player)) {
            mix.merge(survey.cell(c).mainBiome(), 1, Integer::sum);
        }
        return mix;
    }

    /**
     * What the foreign part of this player's next price may ask for: one other player's biomes, nearest first,
     * each with the tribute goods that are truly foreign. Trade needs a difference, so a good only counts when
     * the buyer can't make it on their own land (no home for it there, no vein of that ore) and the biome's
     * owner can. Goods anyone can get anywhere (emeralds, mushrooms) never count.
     *
     * <p>Each claim asks one supplier, and claims take the suppliers in turn (by claim number), so everyone
     * who has something this player lacks is asked equally often: nobody is left with nothing to sell, and two
     * players who each lack what the other has end up buying from each other about as much.
     *
     * <p>Empty until someone can supply something, and then the whole price is local: a claim is never held
     * up by goods nobody has.
     *
     * <p>Without a scarcity preset (the old constructor), the old pool: every biome the player doesn't own.
     */
    public Map<String, List<String>> foreignOffers(ClaimMap map, UUID player) {
        return foreignOffers(map, player, map.extraClaims(player));
    }

    /** As {@link #foreignOffers(ClaimMap, UUID)}, for a given turn in the round of suppliers (claims bought, plus offerings made). */
    public Map<String, List<String>> foreignOffers(ClaimMap map, UUID player, int turnNumber) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (scarcity == null) {
            for (String b : foreignPool(map, player)) out.put(b, economy.biome(b).tribute());
            return out;
        }
        Set<CellPos> mine = map.cellsOf(player);
        if (mine.isEmpty()) return out;
        Holdings buyer = Holdings.of(mine, survey, economy);
        double mx = 0, mz = 0;
        for (CellPos c : mine) {
            mx += c.x();
            mz += c.z();
        }
        mx /= mine.size();
        mz /= mine.size();
        Map<UUID, Set<CellPos>> others = new java.util.TreeMap<>();
        map.all().forEach((cell, owner) -> {
            if (!owner.equals(player)) others.computeIfAbsent(owner, k -> new java.util.HashSet<>()).add(cell);
        });
        record Offer(String biome, double distance) {}
        // Each supplier's biomes with something to sell this buyer, and how near each is.
        List<Map<String, Set<String>>> suppliers = new ArrayList<>();
        List<Map<String, Double>> distances = new ArrayList<>();
        for (Set<CellPos> theirs : others.values()) {
            Holdings seller = Holdings.of(theirs, survey, economy);
            Map<String, Set<String>> sells = new java.util.HashMap<>();
            Map<String, Double> nearest = new java.util.HashMap<>();
            for (CellPos c : theirs) {
                String b = survey.cell(c).mainBiome();
                if (sells.computeIfAbsent(b, k -> foreignGoods(k, buyer, seller)).isEmpty()) continue;
                nearest.merge(b, Math.max(Math.abs(c.x() - mx), Math.abs(c.z() - mz)), Math::min);
            }
            sells.values().removeIf(Set::isEmpty);
            if (sells.isEmpty()) continue;
            suppliers.add(sells);
            distances.add(nearest);
        }
        if (suppliers.isEmpty()) return out;
        // Suppliers in turn: the buyer's id gives each buyer a different starting point.
        int turn = Math.floorMod(turnNumber + player.hashCode(), suppliers.size());
        Map<String, Set<String>> goods = suppliers.get(turn);
        Map<String, Double> nearest = distances.get(turn);
        List<Offer> order = new ArrayList<>();
        for (String b : goods.keySet()) order.add(new Offer(b, nearest.getOrDefault(b, Double.MAX_VALUE)));
        order.sort(java.util.Comparator.comparingDouble(Offer::distance).thenComparing(Offer::biome));
        for (Offer o : order) {
            // Tribute order, so the same world always asks the same way round.
            List<String> items = new ArrayList<>();
            for (String item : economy.biome(o.biome()).tribute()) if (goods.get(o.biome()).contains(item)) items.add(item);
            out.put(o.biome(), items);
        }
        return out;
    }

    /** A biome's tribute goods that the buyer can't make and the seller can; empty for seas and unlisted biomes. */
    private Set<String> foreignGoods(String biome, Holdings buyer, Holdings seller) {
        Set<String> out = new java.util.HashSet<>();
        Economy.Biome e = economy.biome(biome);
        if (e == null || !e.claimable()) return out;
        for (String item : e.tribute()) {
            if (!economy.hasItem(item) || economy.finite(item)) continue;
            if (scarcity.makeHomes(item) == null) continue;
            if (!buyer.makes(item, scarcity) && seller.makes(item, scarcity)) out.add(item);
        }
        return out;
    }

    /** Biomes the player doesn't own, nearest first: around their land, then the rest of the world's land biomes. */
    public List<String> foreignPool(ClaimMap map, UUID player) {
        Set<String> owned = ownedMix(map, player).keySet();
        Set<String> pool = new LinkedHashSet<>();
        Set<CellPos> mine = map.cellsOf(player);
        for (int ring = 1; ring <= 6 && pool.size() < 3; ring++) {
            for (CellPos c : mine) {
                for (int dx = -ring; dx <= ring; dx++) {
                    for (int dz = -ring; dz <= ring; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                        String b = survey.cell(new CellPos(c.x() + dx, c.z() + dz)).mainBiome();
                        Economy.Biome e = economy.biome(b);
                        if (e != null && e.claimable() && !e.tribute().isEmpty() && !owned.contains(b)) pool.add(b);
                    }
                }
            }
        }
        List<String> out = new ArrayList<>(pool);
        economy.biomes().values().stream()
                .filter(b -> b.claimable() && !b.tribute().isEmpty() && !owned.contains(b.id()) && !pool.contains(b.id()))
                .forEach(b -> out.add(b.id()));
        return out;
    }
}
