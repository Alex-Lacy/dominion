package dominion.core;

/**
 * How the Keeper of the Sea's drawn heading and pitch follow the ones the server sends, which come in notches of
 * 360/256 degrees (mobs.keepers.KeeperOfTheSea). Pure Java so it's unit-tested.
 */
public final class KeeperEase {
    private KeeperEase() {}

    /** Share of the turn still to go that is made each tick: three quarters of it is done in two ticks. */
    static final float SHARE = 0.5f;
    /** Degrees from its mark at which it comes to rest on it. */
    static final float REST = 0.01f;

    /** The drawn angle a tick on from {@code from}, following {@code to} the short way round. In degrees; stays within 180 of to. */
    public static float ease(float from, float to) {
        float left = (float) Math.IEEEremainder((double) to - from, 360.0);
        return Math.abs(left) < REST ? to : to - left * (1 - SHARE);
    }
}
