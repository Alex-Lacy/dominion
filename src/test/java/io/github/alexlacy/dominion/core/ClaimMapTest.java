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
        assertEquals(ClaimMap.Shape.INFILL, map.shape(alice, new CellPos(3, 0)));
    }

    @Test
    void onlyANarrowSpurIsAFinger() {
        ClaimMap map = new ClaimMap();
        map.found(alice, new CellPos(0, 0), 4);
        // Off the founding block's edge: touches 3 (side and both corners), plain.
        assertEquals(ClaimMap.Shape.PLAIN, map.shape(alice, new CellPos(2, 0)));
        // Beside the block's corner: touches 2, plain.
        assertEquals(ClaimMap.Shape.PLAIN, map.shape(alice, new CellPos(2, 1)));
        map.claim(alice, new CellPos(2, 0));
        // Straight out from a one-cell spur: touches only the spur's tip.
        assertEquals(ClaimMap.Shape.FINGER, map.shape(alice, new CellPos(3, 0)));
        // Widening the spur instead touches the spur and the block's corner: plain.
        assertEquals(ClaimMap.Shape.PLAIN, map.shape(alice, new CellPos(2, -1)));
    }

    @Test
    void outpostIsASecondStartAwayFromEveryone() {
        ClaimMap map = new ClaimMap();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertEquals(ClaimMap.Result.NOT_FOUNDED, map.checkOutpost(a, new CellPos(20, 0), 4));
        map.found(a, new CellPos(0, 0), 4);
        map.found(b, new CellPos(0, 20), 4);
        assertEquals(ClaimMap.Result.OWN_LAND, map.checkOutpost(a, new CellPos(3, 0), 4), "touching your own land is just claiming");
        assertEquals(ClaimMap.Result.TOO_CLOSE, map.checkOutpost(a, new CellPos(0, 16), 4));
        assertEquals(ClaimMap.Result.OK, map.foundOutpost(a, new CellPos(20, 0), 4));
        assertEquals(10, map.cellsOf(a).size(), "an outpost is a single cell");
        // Later claims can grow from either piece.
        assertEquals(ClaimMap.Result.OK, map.check(a, new CellPos(21, 0)));
        assertEquals(ClaimMap.Result.OK, map.check(a, new CellPos(2, 0)));
        assertEquals(ClaimMap.Result.ALREADY_FOUNDED, map.found(a, new CellPos(40, 0), 4), "the free founding happens once");
    }

    @Test
    void countsCellsAndExtraClaims() {
        ClaimMap map = new ClaimMap();
        assertEquals(0, map.count(alice));
        assertEquals(0, map.extraClaims(alice));
        map.found(alice, new CellPos(0, 0), 3);
        assertEquals(9, map.count(alice));
        assertEquals(0, map.extraClaims(alice));
        map.claim(alice, new CellPos(2, 0));
        assertEquals(10, map.count(alice));
        assertEquals(1, map.extraClaims(alice));
        map.release(new CellPos(2, 0));
        assertEquals(9, map.count(alice));
        assertEquals(0, map.count(bob));
    }

    @Test
    void handingDeedsAwayDoesNotLowerThePrice() {
        ClaimMap map = new ClaimMap();
        map.found(alice, new CellPos(0, 0), 3);
        for (int x = 2; x <= 4; x++) {
            map.claim(alice, new CellPos(x, 0));
            map.recordPurchase(alice);
        }
        assertEquals(3, map.extraClaims(alice));
        // Two deeds go to Bob: Alice still prices as having bought three.
        map.forceClaim(bob, new CellPos(4, 0));
        map.forceClaim(bob, new CellPos(3, 0));
        assertEquals(10, map.count(alice));
        assertEquals(3, map.extraClaims(alice));
        // Cells held still count when they're more: a deed bought by someone else and handed over.
        map.forceClaim(alice, new CellPos(3, 0));
        map.forceClaim(alice, new CellPos(4, 0));
        map.forceClaim(alice, new CellPos(5, 0));
        assertEquals(4, map.extraClaims(alice));
        // A save from before purchases were counted starts from the cells held.
        ClaimMap old = new ClaimMap();
        old.found(bob, new CellPos(20, 20), 3);
        old.forceClaim(bob, new CellPos(22, 20));
        old.forceClaim(bob, new CellPos(23, 20));
        old.claim(bob, new CellPos(24, 20));
        old.recordPurchase(bob);
        assertEquals(3, old.bought(bob));
    }
}
