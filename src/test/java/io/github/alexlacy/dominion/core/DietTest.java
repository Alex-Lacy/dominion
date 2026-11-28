package io.github.alexlacy.dominion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.dominion.core.Diet.Group;
import io.github.alexlacy.dominion.core.Diet.State;
import io.github.alexlacy.dominion.core.Diet.Tier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DietTest {
    static State eatAll(State s, List<Set<Group>> meals, int nutrition, int rounds) {
        for (int r = 0; r < rounds; r++) for (Set<Group> m : meals) s = Diet.eat(s, m, nutrition);
        return s;
    }

    static final List<Set<Group>> ALL_SIX = List.of(Set.of(Group.GRAIN), Set.of(Group.VEGETABLE), Set.of(Group.FRUIT),
            Set.of(Group.MEAT), Set.of(Group.FISH), Set.of(Group.SWEET));

    @Test
    void newPlayersStartNeutral() {
        State s = State.fresh();
        assertEquals(Tier.UNSETTLED, s.tier());
        s = eatAll(s, List.of(Set.of(Group.MEAT)), 8, Diet.SETTLE_MEALS - 1);
        assertEquals(Tier.UNSETTLED, s.tier(), "no penalty before the diet settles");
    }

    @Test
    void steakOnlyIsBland() {
        State s = eatAll(State.fresh(), List.of(Set.of(Group.MEAT)), 8, 20);
        assertEquals(Tier.BLAND, s.tier());
        assertEquals(Set.of(Group.MEAT), s.healthy());
    }

    @Test
    void breadAndSteakIsPlainNoPenalty() {
        State s = eatAll(State.fresh(), List.of(Set.of(Group.MEAT), Set.of(Group.GRAIN)), 6, 10);
        assertEquals(Tier.PLAIN, s.tier());
    }

    @Test
    void rotatingAllSixGroupsThrivesAndStaysThriving() {
        State s = eatAll(State.fresh(), ALL_SIX, 6, 2);
        assertEquals(Tier.THRIVING, s.tier());
        // stays there at every point in the rotation, not just after the last group
        for (int i = 0; i < 30; i++) {
            s = Diet.eat(s, ALL_SIX.get(i % 6), 6);
            assertEquals(Tier.THRIVING, s.tier(), "meal " + i);
        }
    }

    @Test
    void missingOneGroupIsHeartyAndTwoIsWellFed() {
        assertEquals(Tier.HEARTY, eatAll(State.fresh(), ALL_SIX.subList(0, 5), 6, 6).tier());
        assertEquals(Tier.WELL_FED, eatAll(State.fresh(), ALL_SIX.subList(0, 4), 6, 6).tier());
    }

    @Test
    void aSkewedButVariedDietStillCounts() {
        // Mostly steak and bread (what you grow), with fish, fruit, veg and sweets now and then.
        List<Set<Group>> week = List.of(Set.of(Group.MEAT), Set.of(Group.GRAIN), Set.of(Group.MEAT), Set.of(Group.FISH),
                Set.of(Group.GRAIN), Set.of(Group.FRUIT), Set.of(Group.MEAT), Set.of(Group.VEGETABLE), Set.of(Group.SWEET));
        State s = eatAll(State.fresh(), week, 6, 6);
        assertTrue(s.healthy().size() >= 5, "levels " + java.util.Arrays.toString(s.levels()));
    }

    @Test
    void groupsCountByHowFillingTheyAre() {
        // A berry now and then beside steak dinners is not a fruit diet: one berry (2) per six steaks (8 each).
        State s = State.fresh();
        for (int i = 0; i < 40; i++) {
            s = Diet.eat(s, Set.of(Group.FRUIT), 2);
            for (int k = 0; k < 6; k++) s = Diet.eat(s, Set.of(Group.MEAT), 8);
        }
        assertTrue(!s.healthy().contains(Group.FRUIT), "fruit level " + s.level(Group.FRUIT));
        // Two melon slices with every steak is a third of what you eat, and does count.
        for (int i = 0; i < 30; i++) {
            s = Diet.eat(s, Set.of(Group.MEAT), 8);
            s = Diet.eat(s, Set.of(Group.FRUIT), 2);
            s = Diet.eat(s, Set.of(Group.FRUIT), 2);
        }
        assertTrue(s.healthy().contains(Group.FRUIT), "fruit level " + s.level(Group.FRUIT));
    }

    @Test
    void varietyFadesAfterAboutTenMealsWithoutAGroup() {
        State s = eatAll(State.fresh(), ALL_SIX, 6, 4);
        int meals = 0;
        List<Set<Group>> noFish = ALL_SIX.stream().filter(m -> !m.contains(Group.FISH)).toList();
        while (s.healthy().contains(Group.FISH) && meals < 100) {
            s = Diet.eat(s, noFish.get(meals % 5), 6);
            meals++;
        }
        assertTrue(meals >= 6 && meals <= 14, "fish dropped out after " + meals + " meals");
    }

    @Test
    void junkFoodCountsAsAMealInNoGroup() {
        State s = eatAll(State.fresh(), ALL_SIX, 6, 3);
        s = eatAll(s, List.of(Set.of()), 4, 15);
        assertEquals(Tier.BLAND, s.tier());
    }

    @Test
    void stateRoundTrips() {
        State s = eatAll(State.fresh(), ALL_SIX, 6, 2);
        State back = State.parse(s.format());
        assertEquals(s.meals(), back.meals());
        for (Group g : Group.values()) assertEquals(s.level(g), back.level(g), 1e-4);
    }

    @Test
    void tableParsesItemsTagsAndOverrides() throws Exception {
        Diet.Table t = Diet.Table.parse(Files.readString(Path.of("src/main/resources/data/dominion/diet/food_groups.txt")));
        assertTrue(t.problems().isEmpty(), t.problems().toString());
        assertEquals(Set.of(Group.GRAIN, Group.SWEET), t.groups("minecraft:cookie", List.of()));
        assertEquals(Set.of(), t.groups("minecraft:rotten_flesh", List.of()));
        assertEquals(Set.of(Group.FRUIT), t.groups("othermod:mango", List.of("c:foods/fruit")));
        assertEquals(Set.of(), t.groups("othermod:bad_meat", List.of("c:foods/food_poisoning", "c:foods/raw_meat")), "poison first");
        assertNull(t.groups("othermod:mystery", List.of()));
        t.add("othermod:mystery fish\nminecraft:cookie sweet\nbad\nx:y nope", "config");
        assertEquals(Set.of(Group.FISH), t.groups("othermod:mystery", List.of()));
        assertEquals(Set.of(Group.SWEET), t.groups("minecraft:cookie", List.of()));
        assertEquals(2, t.problems().size());
        for (Group g : Group.values()) assertTrue(t.items().values().stream().anyMatch(gs -> gs.contains(g)), g + " has vanilla foods");
    }
}
