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

    public ClaimQuote(ClaimSurvey survey, Economy economy, ClaimPricing pricing, long worldSeed) {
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
     * they hold, their biomes, the foreign biomes around them) is worked out once here, so a map of many open
     * cells costs one pass over their land instead of one per cell. Make a new one after any claim changes.
     */
    public Quoter forPlayer(ClaimMap map, UUID player) {
        return new Quoter(map, player, map.extraClaims(player), ownedMix(map, player), foreignPool(map, player));
    }

    public final class Quoter {
        private final ClaimMap map;
        private final UUID player;
        private final int n;
        private final Map<String, Integer> mix;
        private final List<String> pool;

        private Quoter(ClaimMap map, UUID player, int n, Map<String, Integer> mix, List<String> pool) {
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
