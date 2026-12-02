package io.github.alexlacy.dominion.core;

import java.util.Locale;
import java.util.Map;

/**
 * What a pile of goods is worth on the scale claim prices use (a first bought claim costs about 4), so the two
 * sides of a trade can be compared at a glance. Only goods the economy prices count; the rest are tallied as
 * "other" so nobody mistakes an unpriced diamond sword for nothing.
 *
 * @param value worth of the priced items
 * @param other how many items had no price
 */
public record TradeWorth(double value, int other) {
    /** Item id (minecraft:wheat) to count. */
    public static TradeWorth of(Map<String, Integer> counts, Economy economy) {
        double value = 0;
        int other = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (economy.hasItem(e.getKey())) value += economy.vp(e.getKey()) * e.getValue();
            else other += e.getValue();
        }
        return new TradeWorth(value, other);
    }

    public boolean empty() {
        return value == 0 && other == 0;
    }

    /** "Worth 12.4", "Worth 12.4 + 3 other", "3 unpriced", or "" for nothing. Under 10, one decimal; else whole. */
    public String label() {
        if (empty()) return "";
        if (value == 0) return other + " unpriced";
        String v = value < 10 ? String.format(Locale.ROOT, "%.1f", value) : String.valueOf(Math.round(value));
        return "Worth " + v + (other > 0 ? " + " + other + " other" : "");
    }
}
