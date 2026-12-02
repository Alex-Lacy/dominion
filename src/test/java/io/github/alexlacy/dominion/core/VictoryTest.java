package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VictoryTest {
    final UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3);

    @Test
    void aBiomeNeedsTwoCells() {
        assertEquals(2, Victory.biomePoints(Map.of("plains", 5, "forest", 2, "desert", 1)));
        assertEquals(List.of("forest", "plains"), Victory.scoringBiomes(Map.of("plains", 5, "forest", 2, "desert", 1)));
    }

    @Test
    void largestTerritoryNeedsTenCellsAndAClearLead() {
        assertNull(Victory.largest(Map.of(a, 9, b, 3), null));
        assertEquals(a, Victory.largest(Map.of(a, 10, b, 3), null));
        assertNull(Victory.largest(Map.of(a, 12, b, 12), null), "a tie with no holder gives it to nobody");
    }

    @Test
    void holderKeepsItOnATieAndLosesItToAStrictLead() {
        assertEquals(a, Victory.largest(Map.of(a, 12, b, 12), a));
        assertEquals(b, Victory.largest(Map.of(a, 12, b, 13), a));
        assertNull(Victory.largest(Map.of(a, 12, b, 13, c, 13), a), "two tied above the holder: nobody");
    }

    @Test
    void totalAddsTheParts() {
        assertEquals(3 + 2 + 1 + 2 + 2, new Victory.Score(3, true, 1, 2, true).total());
        assertEquals(3, new Victory.Score(3, false, 0, 0, false).total());
        assertEquals(3 + 2, new Victory.Score(3, false, 0, 0, false, 2).total());
    }

    @Test
    void trophyHunterCountsOnlyThisWorldsTokens() {
        assertTrue(Victory.trophyHunterDone(List.of("frost_zombie", "dune_husk", "extra"), List.of("frost_zombie", "dune_husk")));
        assertTrue(!Victory.trophyHunterDone(List.of("frost_zombie"), List.of("frost_zombie", "dune_husk")));
        assertTrue(!Victory.trophyHunterDone(List.of(), List.of()));
    }
}
