package dominion.core;

/** One drawn angle per axis and keeper. Frames only sample the last tick's turn. */
public final class KeeperAngle {
    private boolean started;
    private double previous, current;

    public void tick(float target) {
        if (!started) {
            previous = current = target;
            started = true;
            return;
        }

        // Express the last pose on the nearest turn to the new target.
        double gap = (target - current) % 360;
        if (gap > 180) gap -= 360;
        if (gap < -180) gap += 360;
        previous = target - gap;
        // Halve the remaining turn each tick, settling exactly below a hundredth of a degree.
        current = Math.abs(gap) < 0.01 ? target : target - gap * 0.5;
    }

    public float sample(float partial, float spawnAngle) {
        return started ? (float) (previous + (current - previous) * partial) : spawnAngle;
    }
}
