package io.github.alexlacy.dominion.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Turns a claim price in VP into item slots, ported from the audit's pick_items. The local share is split over
 * the player's top biomes by cell count, thin biomes borrowing from the rest ({@link #localShares}); from claim 3
 * a foreign slot comes from a biome they don't own.
 * Seeded by world, player and claim number, so a price can't be rerolled.
 */
public final class TributePicker {
    /** One line of a price: qty of item, from a biome. crates is qty / crate size when the qty is past the soft max. */
    public record Slot(String biome, boolean foreign, String item, int qty, double vpAsked, double vpPaid) {
        public double crates(Economy.Slots s) {
            return qty > s.qtySoftMax() ? qty / (double) s.crateSize() : 0;
        }
    }

    private final Economy economy;
    private final ClaimPricing pricing;

    public TributePicker(Economy economy, ClaimPricing pricing) {
        this.economy = economy;
        this.pricing = pricing;
    }

    /**
     * The old form: any tribute item of a foreign biome may be asked. Kept for worlds without a scarcity preset.
     *
     * @param foreignPool biomes the player doesn't own, best first (neighbours); one is picked at random
     */
    public List<Slot> pick(double vp, int k, double fairShare, Map<String, Integer> ownedMix, List<String> foreignPool,
                           long worldSeed, String player, int n) {
        Map<String, List<String>> offers = new java.util.LinkedHashMap<>();
        for (String b : foreignPool) offers.put(b, economy.biome(b).tribute());
        return pick(vp, k, fairShare, ownedMix, offers, worldSeed, player, n);
    }

    /**
     * @param vp            the price in VP
     * @param k             claim number (1 = first extra claim)
     * @param fairShare     F
     * @param ownedMix      biome to number of the player's cells in it
     * @param foreignOffers foreign biomes, nearest first, each with the tribute items the player may be asked
     *                      for from it (goods they can't make themselves and that someone can supply); one of the
     *                      first three is picked at random. Empty: nobody can supply anything yet, so the whole
     *                      price is local.
     */
    public List<Slot> pick(double vp, int k, double fairShare, Map<String, Integer> ownedMix, Map<String, List<String>> foreignOffers,
                           long worldSeed, String player, int n) {
        Economy.Slots s = economy.slots();
        Random rng = new Random(seed(worldSeed, player, n));
        List<String> foreignPool = new ArrayList<>(foreignOffers.keySet());
        double f = pricing.foreignFraction(k, fairShare);
        if (foreignPool.isEmpty()) f = 0;
        double localVp = vp * (1 - f), foreignVp = vp * f;
        List<Map.Entry<String, Integer>> top = ownedMix.entrySet().stream()
                .filter(e -> economy.biome(e.getKey()) != null && !economy.biome(e.getKey()).tribute().isEmpty())
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(Math.max(1, s.maxSlots() - (f > 0 ? 1 : 0)))
                .toList();
        List<Slot> out = new ArrayList<>();
        if (top.isEmpty()) {
            // Only rivers or beaches owned: pay the whole price as foreign goods.
            foreignVp = vp;
            f = foreignPool.isEmpty() ? 0 : 1;
        }
        Map<String, Double> shares = localShares(top);
        for (var e : top) {
            if (shares.get(e.getKey()) <= 0) continue;
            out.add(slot(localVp * shares.get(e.getKey()), e.getKey(), economy.biome(e.getKey()).tribute(), false, rng));
        }
        if (f > 0) {
            foreignVp = Math.max(foreignVp, s.minSlotVp());
            String b = foreignPool.get(rng.nextInt(Math.min(foreignPool.size(), 3)));
            out.add(slot(foreignVp, b, foreignOffers.get(b), true, rng));
        }
        return merge(out);
    }

    /**
     * Each top biome's share of the local price. By cell count, except that a thin biome (n distinct resources,
     * n below 3: stony peaks has only sheep and goats) carries only n/3 of the share its cells would earn; the rest
     * moves to the player's other biomes in proportion to their cells. If every biome is thin, the plain split.
     */
    public Map<String, Double> localShares(List<Map.Entry<String, Integer>> top) {
        Map<String, Double> out = new java.util.LinkedHashMap<>();
        double total = top.stream().mapToInt(Map.Entry::getValue).sum();
        double thinShare = 0, fullCells = 0;
        for (var e : top) {
            int n = economy.resources(e.getKey());
            if (n < Economy.THIN_BELOW) thinShare += e.getValue() / total * n / Economy.THIN_BELOW;
            else fullCells += e.getValue();
        }
        for (var e : top) {
            int n = economy.resources(e.getKey());
            double plain = e.getValue() / total;
            if (fullCells == 0) out.put(e.getKey(), plain);
            else if (n < Economy.THIN_BELOW) out.put(e.getKey(), plain * n / Economy.THIN_BELOW);
            else out.put(e.getKey(), (1 - thinShare) * e.getValue() / fullCells);
        }
        return out;
    }

    /** Two slots that picked the same item (from the same side) become one line. */
    private static List<Slot> merge(List<Slot> slots) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : slots) {
            int i = 0;
            while (i < out.size() && !(out.get(i).item().equals(s.item()) && out.get(i).foreign() == s.foreign())) i++;
            if (i == out.size()) {
                out.add(s);
            } else {
                Slot o = out.get(i);
                out.set(i, new Slot(o.biome(), o.foreign(), o.item(), o.qty() + s.qty(), o.vpAsked() + s.vpAsked(), o.vpPaid() + s.vpPaid()));
            }
        }
        return out;
    }

    private Slot slot(double vp, String biome, List<String> items, boolean foreign, Random rng) {
        Economy.Slots s = economy.slots();
        record Cand(String item, double qty) {}
        List<Cand> cands = items.stream()
                .filter(it -> economy.hasItem(it) && !economy.finite(it))
                .map(it -> new Cand(it, vp / economy.vp(it))).toList();
        if (cands.isEmpty()) throw new IllegalStateException(biome + " has no tribute items");
        List<Cand> good = cands.stream().filter(c -> c.qty() >= s.qtyMin() && c.qty() <= s.qtySoftMax()).toList();
        Cand pick;
        if (!good.isEmpty()) {
            pick = good.get(rng.nextInt(good.size()));
        } else if (cands.stream().allMatch(c -> c.qty() < s.qtyMin())) {
            // Small slot: the item whose rounded quantity lands closest to the value asked.
            pick = cands.stream().min(Comparator.comparingDouble(c -> Math.abs(Math.max(1, Math.round(c.qty())) - c.qty()) / Math.max(c.qty(), 1e-9))).get();
        } else {
            pick = cands.stream().max(Comparator.comparingDouble(c -> economy.vp(c.item()))).get();
        }
        int qty = (int) Math.max(1, Math.round(pick.qty()));
        return new Slot(biome, foreign, pick.item(), qty, vp, qty * economy.vp(pick.item()));
    }

    static long seed(long worldSeed, String player, int n) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((worldSeed + ":" + player + ":" + n).getBytes(StandardCharsets.UTF_8));
            long v = 0;
            for (int i = 0; i < 8; i++) v = (v << 8) | (h[i] & 0xff);
            return v;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
