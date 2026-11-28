package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class TreatyTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();

    @Test
    void treatiesAreOneWayAndSurviveSaving() {
        Treaty.Table t = new Treaty.Table();
        assertEquals(Treaty.Tier.NONE, t.get(a, b));
        var g = t.sign(a, b, Treaty.Tier.TRUST, "B keeps the north gate shut.\nNo pigs.");
        assertEquals(Treaty.Tier.TRUST, t.get(a, b));
        assertEquals(Treaty.Tier.NONE, t.get(b, a), "one way: B granted A nothing");
        assertEquals(Treaty.Tier.ALLIANCE, t.get(a, a));
        Treaty.Table again = Treaty.Table.parse(t.format());
        assertEquals(Treaty.Tier.TRUST, again.get(a, b));
        assertEquals("B keeps the north gate shut. No pigs.", again.bySerial(g.serial()).terms());
        assertEquals(1, again.of(b).size());
        // Serials keep counting after a reload, so a void copy never matches a new treaty.
        var g2 = again.sign(b, a, Treaty.Tier.PASSAGE, "");
        assertTrue(g2.serial() > g.serial());
        assertEquals(2, again.of(a).size());
        assertEquals(2, again.endBetween(b, a));
        assertEquals(Treaty.Tier.NONE, again.get(a, b));
    }

    @Test
    void aNewTreatyReplacesTheOldAndVoidingEndsIt() {
        Treaty.Table t = new Treaty.Table();
        var old = t.sign(a, b, Treaty.Tier.ALLIANCE, "");
        var now = t.sign(a, b, Treaty.Tier.PASSAGE, "");
        assertEquals(Treaty.Tier.PASSAGE, t.get(a, b));
        assertNull(t.bySerial(old.serial()));
        assertNull(t.voidSerial(old.serial()), "the old copy is already superseded");
        assertEquals(now, t.voidSerial(now.serial()));
        assertEquals(Treaty.Tier.NONE, t.get(a, b));
        t.sign(c, b, Treaty.Tier.TRUST, "x".repeat(500));
        assertEquals(Treaty.MAX_TERMS, t.of(c).get(0).terms().length());
    }

    @Test
    void oldMutualTreatiesBecomeOneEachWay() {
        Treaty.Table t = Treaty.Table.parse(a + " " + b + " trust\n");
        assertEquals(Treaty.Tier.TRUST, t.get(a, b));
        assertEquals(Treaty.Tier.TRUST, t.get(b, a));
    }

    @Test
    void tiersIncludeTheOnesBelow() {
        assertTrue(Treaty.Tier.ALLIANCE.atLeast(Treaty.Tier.TRUST));
        assertTrue(Treaty.Tier.TRUST.atLeast(Treaty.Tier.PASSAGE));
        assertTrue(!Treaty.Tier.PASSAGE.atLeast(Treaty.Tier.TRUST));
        assertEquals(Treaty.Tier.ALLIANCE, Treaty.Tier.byId("Alliance"));
    }
}
