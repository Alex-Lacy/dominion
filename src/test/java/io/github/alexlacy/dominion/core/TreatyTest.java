package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class TreatyTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();

    @Test
    void treatiesAreMutualAndSurviveSaving() {
        Treaty.Table t = new Treaty.Table();
        assertEquals(Treaty.Tier.NONE, t.get(a, b));
        t.set(a, b, Treaty.Tier.TRUST);
        assertEquals(Treaty.Tier.TRUST, t.get(b, a));
        assertEquals(Treaty.Tier.NONE, t.get(a, c));
        Treaty.Table again = Treaty.Table.parse(t.format());
        assertEquals(Treaty.Tier.TRUST, again.get(a, b));
        assertEquals(1, again.of(b).size());
        again.set(b, a, Treaty.Tier.NONE);
        assertEquals(Treaty.Tier.NONE, again.get(a, b));
        assertTrue(again.format().isEmpty());
    }

    @Test
    void tiersIncludeTheOnesBelow() {
        assertTrue(Treaty.Tier.ALLIANCE.atLeast(Treaty.Tier.TRUST));
        assertTrue(Treaty.Tier.TRUST.atLeast(Treaty.Tier.PASSAGE));
        assertTrue(!Treaty.Tier.PASSAGE.atLeast(Treaty.Tier.TRUST));
        assertEquals(Treaty.Tier.ALLIANCE, Treaty.Tier.byId("Alliance"));
    }
}
