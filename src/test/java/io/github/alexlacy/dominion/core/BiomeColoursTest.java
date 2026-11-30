package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class BiomeColoursTest {
    @Test
    void nearbyBiomesDifferAndOrderMatters() {
        assertNotEquals(BiomeColours.rgb("minecraft:forest"), BiomeColours.rgb("minecraft:dark_forest"));
        assertEquals(BiomeColours.rgb("minecraft:snowy_plains"), BiomeColours.rgb("minecraft:snowy_taiga"));
        assertNotEquals(BiomeColours.rgb("minecraft:desert"), BiomeColours.rgb("minecraft:badlands"));
        assertEquals(BiomeColours.rgb("minecraft:eroded_badlands"), BiomeColours.rgb("minecraft:wooded_badlands"));
        assertNotEquals(BiomeColours.rgb("minecraft:ocean"), BiomeColours.rgb("minecraft:frozen_ocean"));
    }

    @Test
    void unknownGetsTheDefault() {
        assertEquals(0x7fa650, BiomeColours.rgb("somemod:weird_place"));
        assertEquals(0x7fa650, BiomeColours.rgb(null));
    }
}
