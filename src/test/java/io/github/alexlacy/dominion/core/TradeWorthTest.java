package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TradeWorthTest {
    private static final Economy ECONOMY = Economy.parse("""
            slot 8 256 576 4 0.4
            item minecraft:oak_log 0.08
            item minecraft:diamond 2.0
            """);

    @Test
    void addsUpPricedGoods() {
        TradeWorth w = TradeWorth.of(Map.of("minecraft:oak_log", 50, "minecraft:diamond", 3), ECONOMY);
        assertEquals(10.0, w.value(), 1e-9);
        assertEquals(0, w.other());
        assertEquals("Worth 10", w.label());
    }

    @Test
    void smallWorthKeepsADecimal() {
        assertEquals("Worth 0.8", TradeWorth.of(Map.of("minecraft:oak_log", 10), ECONOMY).label());
    }

    @Test
    void unpricedGoodsAreCountedNotValued() {
        TradeWorth w = TradeWorth.of(Map.of("minecraft:diamond", 1, "minecraft:diamond_sword", 2), ECONOMY);
        assertEquals(2.0, w.value(), 1e-9);
        assertEquals("Worth 2.0 + 2 other", w.label());
        assertEquals("2 unpriced", TradeWorth.of(Map.of("minecraft:diamond_sword", 2), ECONOMY).label());
    }

    @Test
    void nothingHasNoLabel() {
        assertTrue(TradeWorth.of(Map.of(), ECONOMY).empty());
        assertEquals("", TradeWorth.of(Map.of(), ECONOMY).label());
    }
}
