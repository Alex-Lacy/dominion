package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OfferingsTest {
    private static final long DAY = 86_400_000L;

    @Test
    void aPeriodLastsItsDays() {
        long start = 7 * DAY * 2900;
        assertEquals(2900, Offerings.period(start, 7));
        assertEquals(2900, Offerings.period(start + 7 * DAY - 1, 7));
        assertEquals(2901, Offerings.period(start + 7 * DAY, 7));
        assertEquals(Offerings.period(start, 1) + 3, Offerings.period(start + 3 * DAY, 1));
    }

    @Test
    void oneOfferingAPeriod() {
        Offerings.Tally t = Offerings.Tally.NONE;
        assertTrue(t.due(2900));
        t = t.offered(2900);
        assertEquals(1, t.made());
        assertFalse(t.due(2900));
        assertTrue(t.due(2901));
        // A missed period isn't made up for: still one at a time.
        assertTrue(t.due(2905));
        assertEquals(2, t.offered(2905).made());
    }

    @Test
    void daysUntilTheNextOne() {
        long start = 7 * DAY * 2900;
        assertEquals(7, Offerings.daysUntilNext(start, 7));
        assertEquals(1, Offerings.daysUntilNext(start + 7 * DAY - 1, 7));
        assertEquals(4, Offerings.daysUntilNext(start + 3 * DAY + 5, 7));
    }

    @Test
    void offeringsAddUpToPoints() {
        assertEquals(0, Offerings.points(3, 4));
        assertEquals(1, Offerings.points(4, 4));
        assertEquals(4, Offerings.points(16, 4));
        assertEquals(0, Offerings.points(16, 0));
    }
}
