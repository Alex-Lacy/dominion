package io.github.alexlacy.dominion.core;

/** The timing rules for /unstuck and its blocks, pure Java so they can be unit tested. */
public final class UnstuckRules {
    private UnstuckRules() {}

    /** A placed block stays whole for its first quarter, then cracks in 3 stages over the rest, so the countdown shows. */
    static int crackSpan(int life) {
        return Math.max(1, life - life / 4);
    }

    /** Crack stage 0 (whole) to 3 (about to go) for a block this many ticks old with this lifetime. */
    public static int crackStage(long age, int life) {
        int span = crackSpan(life);
        long start = life - span;
        if (age < start) return 0;
        return (int) Math.min(3, 1 + (age - start) * 3 / Math.max(1, span));
    }

    /** Ticks from now until the next crack stage or the end, at least 1. */
    public static int nextTick(long age, int life) {
        int span = crackSpan(life);
        long start = life - span;
        long next;
        if (age < start) {
            next = start;
        } else {
            int stage = crackStage(age, life);
            next = stage >= 3 ? life : start + (long) stage * span / 3;
            if (next <= age) next = life;
        }
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE, next - age));
    }

    /** Milliseconds of cooldown left, or 0 if /unstuck may be used. */
    public static long cooldownLeft(long lastUseMillis, long nowMillis, int cooldownMinutes) {
        if (lastUseMillis <= 0) return 0;
        return Math.max(0, lastUseMillis + cooldownMinutes * 60_000L - nowMillis);
    }

    /** "1h 05m", "12m", or "45s". */
    public static String hoursMinutes(long millis) {
        long s = (millis + 999) / 1000;
        if (s < 60) return s + "s";
        long m = (s + 59) / 60;
        return m >= 60 ? (m / 60) + "h " + String.format(java.util.Locale.ROOT, "%02d", m % 60) + "m" : m + "m";
    }

    /** "4:59": minutes and seconds, for the item's countdown. */
    public static String minutesSeconds(long ticks) {
        long s = Math.max(0, (ticks + 19) / 20);
        return (s / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", s % 60);
    }

    /** Horizontal (x/z) distance, in blocks, from the /unstuck anchor. */
    public static double horizontal(double ax, double az, double bx, double bz) {
        return Math.hypot(ax - bx, az - bz);
    }
}
