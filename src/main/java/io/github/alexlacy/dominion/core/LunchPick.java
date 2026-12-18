package io.github.alexlacy.dominion.core;

import java.util.List;
import java.util.Set;

/**
 * Which food a lunch box feeds (pure Java, unit tested). The pick is the food that raises the player's lowest food
 * group the most, ties going to the smaller meal, among the foods that fit the hunger bar without waste. If none
 * fits and hunger is at or below FLOOR, it feeds the smallest food anyway, so a box of Feasts doesn't wait until
 * the player can't sprint.
 */
public final class LunchPick {
    private LunchPick() {}

    /** Full hunger bar. */
    public static final int FULL = 20;
    /** At or below this hunger, a food that doesn't fit is fed anyway (the smallest one). */
    public static final int FLOOR = 7;

    /** A food in the box: its hunger and its food groups (empty if it has none). */
    public record Food(int nutrition, Set<Diet.Group> groups) {}

    /**
     * The index of the food to feed, or -1 for none. manual: the player asked (right-click), so the floor rule
     * applies whenever they can eat at all.
     */
    public static int pick(List<Food> foods, Diet.State diet, int hunger, boolean manual) {
        if (foods.isEmpty() || hunger >= FULL) return -1;
        Diet.Group lowest = Diet.Group.GRAIN;
        for (Diet.Group g : Diet.Group.values()) if (diet.level(g) < diet.level(lowest)) lowest = g;
        int best = -1;
        double bestGain = 0;
        for (int i = 0; i < foods.size(); i++) {
            Food f = foods.get(i);
            if (f.nutrition() > FULL - hunger) continue;
            double gain = f.groups().isEmpty() ? 0 : Diet.eat(diet, f.groups(), f.nutrition()).level(lowest) - diet.level(lowest);
            if (best < 0 || gain > bestGain + 1e-9 || (Math.abs(gain - bestGain) <= 1e-9 && f.nutrition() < foods.get(best).nutrition())) {
                best = i;
                bestGain = gain;
            }
        }
        if (best >= 0) return best;
        if (hunger > FLOOR && !manual) return -1;
        int smallest = 0;
        for (int i = 1; i < foods.size(); i++) if (foods.get(i).nutrition() < foods.get(smallest).nutrition()) smallest = i;
        return smallest;
    }
}
