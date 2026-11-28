package io.github.alexlacy.dominion.core;

/**
 * Which way a key pans the claim table map. Minecraft 26.x reports keys as SDL keycodes (the letter's own
 * character for letters, 0x4000004F.. for the arrows), not the old GLFW numbers, which is why the first
 * version, written against GLFW codes, did nothing. The screen also accepts the player's movement keys.
 */
public final class PanKeys {
    private PanKeys() {}

    public static final int RIGHT = 0x4000004F, LEFT = 0x40000050, DOWN = 0x40000051, UP = 0x40000052;

    /** {dx, dz} in cells for one press (north is -z), or null if the key doesn't pan. */
    public static int[] direction(int keycode, int step) {
        return switch (keycode) {
            case UP, 'w' -> new int[] {0, -step};
            case DOWN, 's' -> new int[] {0, step};
            case LEFT, 'a' -> new int[] {-step, 0};
            case RIGHT, 'd' -> new int[] {step, 0};
            default -> null;
        };
    }
}
