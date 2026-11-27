package io.github.alexlacy.dominion.planner;

/** Small deterministic 2D value noise with octaves. No Minecraft classes, so the planner is testable on its own. */
public final class ValueNoise {
    private final long seed;

    public ValueNoise(long seed) {
        this.seed = seed;
    }

    private double hash(long x, long z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= (h >>> 33);
        h *= 0xFF51AFD7ED558CCDL;
        h ^= (h >>> 33);
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= (h >>> 33);
        return ((h >>> 11) * 0x1.0p-53) * 2.0 - 1.0;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    /** Value noise in [-1, 1] with a feature size of 1 unit. */
    public double sample(double x, double z) {
        long x0 = (long) Math.floor(x), z0 = (long) Math.floor(z);
        double tx = smooth(x - x0), tz = smooth(z - z0);
        double a = hash(x0, z0), b = hash(x0 + 1, z0), c = hash(x0, z0 + 1), d = hash(x0 + 1, z0 + 1);
        double top = a + (b - a) * tx, bottom = c + (d - c) * tx;
        return top + (bottom - top) * tz;
    }

    /** Fractal sum of octaves, roughly in [-1, 1]. */
    public double fbm(double x, double z, int octaves) {
        double sum = 0, amp = 1, norm = 0, freq = 1;
        for (int i = 0; i < octaves; i++) {
            sum += amp * sample(x * freq + i * 17.31, z * freq - i * 9.73);
            norm += amp;
            amp *= 0.5;
            freq *= 2.03;
        }
        return sum / norm;
    }
}
