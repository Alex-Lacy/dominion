package io.github.alexlacy.dominion.core;

/**
 * The offering at the Founding Altar: once a period (a week by default) a player may give goods priced like
 * their next claim, with the same foreign share, and offerings add up to victory points. It is the sink that
 * lasts: claim prices stop asking for foreign goods when the land runs out, the altar never does. Missing a
 * period costs nothing; there is only something to gain.
 *
 * <p>Periods are real days counted from 1970 (UTC), so everyone's week turns over at the same moment whether or
 * not the server was up.
 */
public final class Offerings {
    private static final long DAY_MS = 86_400_000L;

    private Offerings() {}

    /** How many a player has made, and the period of the last one (-1: none yet). */
    public record Tally(int made, long lastPeriod) {
        public static final Tally NONE = new Tally(0, -1);

        public boolean due(long period) {
            return lastPeriod < period;
        }

        public Tally offered(long period) {
            return new Tally(made + 1, period);
        }
    }

    /** The period a moment falls in; days is the period's length (at least 1). */
    public static long period(long epochMillis, int days) {
        return Math.floorDiv(epochMillis, DAY_MS * Math.max(1, days));
    }

    /** Whole days, rounded up, until the next period opens (at least 1). */
    public static int daysUntilNext(long epochMillis, int days) {
        long length = DAY_MS * Math.max(1, days);
        long left = length - Math.floorMod(epochMillis, length);
        return (int) Math.max(1, (left + DAY_MS - 1) / DAY_MS);
    }

    /** Victory points for this many offerings: one for every perPoint (0 or less: none). */
    public static int points(int made, int perPoint) {
        return perPoint <= 0 ? 0 : made / perPoint;
    }

    /** "This week's offering" for 7 days, "Today's offering" for 1, else "This offering". */
    public static String name(int days) {
        return days == 7 ? "This week's offering" : days == 1 ? "Today's offering" : "This offering";
    }
}
