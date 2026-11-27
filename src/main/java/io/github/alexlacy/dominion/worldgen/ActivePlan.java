package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.PlannerConfig;

/**
 * The continent plan of the running server's overworld, or null when the overworld is not a
 * Dominion world. Set when the overworld loads (from its seed), cleared when the server stops.
 */
public final class ActivePlan {
    private static volatile ContinentPlan plan;

    private ActivePlan() {}

    public static ContinentPlan get() {
        return plan;
    }

    public static ContinentPlan activate(long seed) {
        ContinentPlan current = plan;
        if (current == null || current.seed() != seed) {
            current = ContinentPlan.create(seed, PlannerConfig.defaults());
            plan = current;
        }
        return current;
    }

    public static void clear() {
        plan = null;
    }
}
