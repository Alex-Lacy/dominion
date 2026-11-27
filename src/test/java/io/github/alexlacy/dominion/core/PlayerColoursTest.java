package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlayerColoursTest {
    @Test
    void sixteenPlayersGetSixteenDifferentColours() {
        List<Integer> used = new ArrayList<>();
        for (int i = 0; i < 16; i++) used.add(PlayerColours.nextFree(used));
        assertEquals(16, new HashSet<>(used).size());
        var rgb = new HashSet<Integer>();
        for (int u : used) rgb.add(PlayerColours.rgb(u));
        assertEquals(16, rgb.size());
    }

    @Test
    void aFreedColourIsReused() {
        List<Integer> used = new ArrayList<>(List.of(0, 1, 2));
        assertEquals(3, PlayerColours.nextFree(used));
        used.remove(Integer.valueOf(1));
        assertEquals(1, PlayerColours.nextFree(used));
    }

    @Test
    void namesRoundTrip() {
        for (int i = 0; i < PlayerColours.count(); i++) assertEquals(i, PlayerColours.byName(PlayerColours.name(i).toUpperCase()));
        assertEquals(-1, PlayerColours.byName("beige"));
        assertNotEquals(PlayerColours.rgb(0), PlayerColours.rgb(1));
    }
}
