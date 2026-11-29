package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Golden values come from the design audit (audit/model.py) on the default world: 607 cells, 6 players. */
class ClaimPricingTest {
    private static final double F = 607.0 / 6.0;
    private final ClaimPricing pricing = new ClaimPricing(PriceConfig.defaults());

    @Test
    void basePriceMatchesAudit() {
        assertEquals(4.352189537072011, pricing.calibrateP0(F), 1e-6);
        assertEquals(47.2199876795668, pricing.calibrateP0(10), 1e-5);
        assertEquals(2.1869428517685936, pricing.calibrateP0(200), 1e-6);
    }

    @Test
    void referencePlayerReachesFairShareIn45Hours() {
        double p0 = pricing.calibrateP0(F);
        assertEquals(45.0, pricing.referenceHours(F, p0), 1e-3);
    }

    @Test
    void ladderMatchesAudit() {
        double p0 = pricing.calibrateP0(F);
        double[] expected = {4.352189537072011, 5.207815026018478, 5.769042169357049, 6.213274567123339, 6.595511637847577, 6.940005412002479};
        for (int n = 0; n < expected.length; n++) {
            assertEquals(expected[n], pricing.priceVp(n, F, p0), 1e-6, "claim " + (n + 1));
        }
    }

    @Test
    void foreignShareStartsAtClaim3AndStaysUnder35Percent() {
        assertEquals(0.0, pricing.foreignFraction(1, F));
        assertEquals(0.0, pricing.foreignFraction(2, F));
        assertEquals(0.15, pricing.foreignFraction(3, F), 1e-12);
        assertEquals(0.1577534521694723, pricing.foreignFraction(4, F), 1e-9);
        assertTrue(pricing.foreignFraction(10_000_000, F) <= 0.35);
    }

    @Test
    void priceRisesAndStaysFiniteToTenMillionClaims() {
        for (double f : new double[] {1, 10, 200, 5000, 100000}) {
            double p0 = 1.0;
            double prev = 0;
            for (int n = 0; n <= 10_000_000; n += (n < 1000 ? 1 : 997)) {
                double unit = pricing.ramp(n) * pricing.sizePressure(n, f);
                assertTrue(Double.isFinite(unit) && unit > prev, "F=" + f + " n=" + n);
                prev = unit;
            }
        }
    }

    @Test
    void cellValueIsClampedAndInfillDiscounted() {
        assertEquals(2.0, pricing.clampValue(9));
        assertEquals(0.5, pricing.clampValue(0.1));
        double p0 = pricing.calibrateP0(F);
        assertEquals(pricing.priceVp(10, F, p0) * 0.8, pricing.priceVp(10, F, p0, 1.0, true), 1e-9);
        assertEquals(pricing.priceVp(10, F, p0) * 1.1, pricing.priceVp(10, F, p0, 1.0, ClaimMap.Shape.FINGER), 1e-9);
    }
}
