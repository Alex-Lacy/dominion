package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class PanKeysTest {
    @Test
    void wasdAndArrowsPanTheMap() {
        assertArrayEquals(new int[] {0, -3}, PanKeys.direction('w', 3));
        assertArrayEquals(new int[] {0, 3}, PanKeys.direction('s', 3));
        assertArrayEquals(new int[] {-3, 0}, PanKeys.direction('a', 3));
        assertArrayEquals(new int[] {3, 0}, PanKeys.direction('d', 3));
        // SDL arrow keycodes, as KeyboardHandler.keyPress switches on them for focus navigation.
        assertArrayEquals(new int[] {0, -3}, PanKeys.direction(1073741906, 3));
        assertArrayEquals(new int[] {0, 3}, PanKeys.direction(1073741905, 3));
        assertArrayEquals(new int[] {-3, 0}, PanKeys.direction(1073741904, 3));
        assertArrayEquals(new int[] {3, 0}, PanKeys.direction(1073741903, 3));
    }

    @Test
    void otherKeysDoNothing() {
        assertNull(PanKeys.direction('e', 3));
        assertNull(PanKeys.direction(256, 3)); // the old GLFW escape
        assertNull(PanKeys.direction(87, 3)); // GLFW's W: SDL letters are lower case
    }
}
