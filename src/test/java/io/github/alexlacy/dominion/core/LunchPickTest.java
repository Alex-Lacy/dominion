package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The lunch box's pick: no waste, the lowest group first, the smaller meal on a tie, and the floor at hunger 7. */
class LunchPickTest {
    private static final LunchPick.Food BREAD = new LunchPick.Food(5, Set.of(Diet.Group.GRAIN));
    private static final LunchPick.Food STEAK = new LunchPick.Food(8, Set.of(Diet.Group.MEAT));
    private static final LunchPick.Food FEAST = new LunchPick.Food(14, EnumSet.allOf(Diet.Group.class));
    private static final LunchPick.Food SALMON = new LunchPick.Food(6, Set.of(Diet.Group.FISH));

    /** A diet with every group at 0.2 except fish, which is low. */
    private static Diet.State lowOnFish() {
        double[] l = {0.2, 0.2, 0.2, 0.2, 0.02, 0.2};
        return new Diet.State(l, 20);
    }

    @Test
    void feedsTheLowestGroupWithoutWaste() {
        assertEquals(1, LunchPick.pick(List.of(BREAD, SALMON, STEAK), lowOnFish(), 12, false));
    }

    @Test
    void waitsRatherThanWaste() {
        // Hunger 15: only 5 points of room. Bread fits, the others don't.
        assertEquals(1, LunchPick.pick(List.of(STEAK, BREAD), lowOnFish(), 15, false));
        assertEquals(-1, LunchPick.pick(List.of(STEAK, FEAST), lowOnFish(), 15, false));
    }

    @Test
    void theFloorFeedsTheSmallestAnyway() {
        // A box of Feasts: at hunger 8 it waits, at 7 it feeds.
        assertEquals(-1, LunchPick.pick(List.of(FEAST, FEAST), lowOnFish(), 8, false));
        assertEquals(0, LunchPick.pick(List.of(FEAST, FEAST), lowOnFish(), 7, false));
        assertEquals(1, LunchPick.pick(List.of(FEAST, STEAK), lowOnFish(), 7, false), "the steak fits, so it is fed before the floor rule");
    }

    @Test
    void tiesGoToTheSmallerMeal() {
        // Neither food helps fish: the smaller one wins.
        assertEquals(1, LunchPick.pick(List.of(STEAK, BREAD), lowOnFish(), 0, false));
    }

    @Test
    void manualEatsWhenever() {
        assertEquals(0, LunchPick.pick(List.of(FEAST), lowOnFish(), 15, true));
        assertEquals(-1, LunchPick.pick(List.of(FEAST), lowOnFish(), 20, true));
    }
}
