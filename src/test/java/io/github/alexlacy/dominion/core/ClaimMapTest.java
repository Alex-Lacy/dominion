package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ClaimMapTest {
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    @Test
    void foundingClaimsThreeByThree() {
        ClaimMap map = new ClaimMap();
        assertEquals(ClaimMap.Result.OK, map.found(alice, new CellPos(0, 0), 4));
        assertEquals(9, map.cellsOf(alice).size());
        assertEquals(0, map.extraClaims(alice));
        assertEquals(ClaimMap.Result.ALREADY_FOUNDED, map.found(alice, new CellPos(50, 50), 4));
    }

    @Test
    void foundingNeedsDistanceFromOtherClaims() {
        ClaimMap map = new ClaimMap();
        map.found(alice, new CellPos(0, 0), 4);
        assertEquals(ClaimMap.Result.TOO_CLOSE, map.found(bob, new CellPos(4, 0), 4));
        assertEquals(ClaimMap.Result.OK, map.found(bob, new CellPos(6, 0), 4));
    }

    @Test
    void claimsMustTouchByEdgeNotCorner() {
        ClaimMap map = new ClaimMap();
        map.found(alice, new CellPos(0, 0), 4);
        assertEquals(ClaimMap.Result.NOT_CONTIGUOUS, map.claim(alice, new CellPos(2, 2)));
        assertEquals(ClaimMap.Result.OK, map.claim(alice, new CellPos(2, 1)));
        assertEquals(ClaimMap.Result.OK, map.claim(alice, new CellPos(2, 2)));
        assertEquals(2, map.extraClaims(alice));
        assertEquals(ClaimMap.Result.ALREADY_CLAIMED, map.claim(alice, new CellPos(0, 0)));
        assertEquals(ClaimMap.Result.NOT_FOUNDED, map.claim(bob, new CellPos(3, 3)));
    }

    @Test
    void infillNeedsThreeOwnedNeighbours() {
        ClaimMap map = new ClaimMap();
        map.found(alice, new CellPos(0, 0), 4);
        map.claim(alice, new CellPos(2, 0));
        map.claim(alice, new CellPos(2, -1));
        map.claim(alice, new CellPos(3, -1));
        map.claim(alice, new CellPos(4, -1));
        map.claim(alice, new CellPos(4, 0));
        assertTrue(map.isInfill(alice, new CellPos(3, 0)));
    }
}
