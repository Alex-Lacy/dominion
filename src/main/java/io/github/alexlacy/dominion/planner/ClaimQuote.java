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
    public record Quote(ClaimMap.Result check, int claimNumber, double vp, double cellValue, boolean infill, List<TributePicker.Slot> slots) {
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

    private volatile java.util.function.ToDoubleFunction<UUID> discount = u -> 1.0;

    /** A per-player multiplier on prices (villagers living in their land). */
    public void setDiscount(java.util.function.ToDoubleFunction<UUID> discount) {
        this.discount = discount;
    }

    /** A multiplier on every price (the claimPriceScale setting). */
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
        ClaimMap.Result check = map.check(player, cell);
        if (check == ClaimMap.Result.OK && !survey.cell(cell).claimable()) check = ClaimMap.Result.NOT_CLAIMABLE;
        int n = map.extraClaims(player);
        double fair = survey.layout().fairShare();
        double value = survey.cellValue(cell, economy);
        boolean infill = map.isInfill(player, cell);
        double vp = pricing.priceVp(n, fair, p0, value, infill) * scale.getAsDouble() * discount.applyAsDouble(player);
        List<TributePicker.Slot> slots = new TributePicker(economy, pricing)
                .pick(vp, n + 1, fair, ownedMix(map, player), foreignPool(map, player), worldSeed, player.toString(), n);
        return new Quote(check, n + 1, vp, pricing.clampValue(value), infill, slots);
    }

    /**
     * The price of an outpost: the 3x3 around centre, priced as the player's next nine claims of those cells
     * (no infill discount), paid in goods from the biomes they own now, plus foreign goods like any later claim.
     */
    public Quote outpost(ClaimMap map, UUID player, CellPos centre, int minGapCells) {
        ClaimMap.Result check = map.checkOutpost(player, centre, minGapCells);
        int n = map.extraClaims(player);
        double fair = survey.layout().fairShare();
        double vp = 0, value = 0;
        int k = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                CellPos c = new CellPos(centre.x() + dx, centre.z() + dz);
                double v = survey.cellValue(c, economy);
                value += pricing.clampValue(v) / 9;
                vp += pricing.priceVp(n + k, fair, p0, v, false);
                k++;
            }
        }
        if (check == ClaimMap.Result.OK && !survey.cell(centre).claimable()) check = ClaimMap.Result.NOT_CLAIMABLE;
        vp *= scale.getAsDouble();
        // Its own seed stream (claim numbers past a million), so it never repeats an ordinary claim's goods.
        List<TributePicker.Slot> slots = new TributePicker(economy, pricing)
                .pick(vp, n + 1, fair, ownedMix(map, player), foreignPool(map, player), worldSeed, player.toString(), 1_000_000 + n);
        return new Quote(check, n + 1, vp, value, false, slots);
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
