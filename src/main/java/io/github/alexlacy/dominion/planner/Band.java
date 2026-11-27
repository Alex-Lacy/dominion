package io.github.alexlacy.dominion.planner;

/** Climate bands from cold to hot, in the order they run across the continent. */
public enum Band {
    FROZEN, BOREAL, TEMPERATE, WET, ARID;

    /** Frozen land never borders hot land. */
    public boolean compatibleWith(Band other) {
        boolean cold = this == FROZEN, otherCold = other == FROZEN;
        boolean hot = this == WET || this == ARID, otherHot = other == WET || other == ARID;
        return !((cold && otherHot) || (hot && otherCold));
    }
}
