package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Nutritional variety, pure Java so the balance is unit-tested.
 *
 * <p>Every food belongs to up to a few of six groups. Each player has a level per group: a moving average of
 * the share of their recent meals that group made up, weighted by how filling each meal was, so a snack
 * counts for less than a meal and nothing can be gamed by nibbling berries. A group is "in your diet" while
 * its level is at least {@link #HEALTHY} (about half its fair share of 1/6). The number of groups in your
 * diet sets a tier: a varied diet gives extra hearts; eating one thing only makes meals a little less
 * satisfying. Nothing applies until {@link #SETTLE_MEALS} meals have been eaten, so new players start neutral.
 */
public final class Diet {
    private Diet() {}

    public enum Group {
        GRAIN("Grain", "bread, cookies, cake"),
        VEGETABLE("Vegetables", "carrots, potatoes, beetroot, mushroom stew, kelp"),
        FRUIT("Fruit", "apples, melon, berries, chorus fruit"),
        MEAT("Meat", "beef, pork, mutton, chicken, rabbit"),
        FISH("Fish", "cod, salmon, tropical fish"),
        SWEET("Sweets", "honey, cookies, cake, pumpkin pie");

        public final String title, examples;

        Group(String title, String examples) {
            this.title = title;
            this.examples = examples;
        }
    }

    public static final int GROUPS = Group.values().length;
    /** Level at which a group counts as part of your diet. */
    public static final double HEALTHY = 0.08;
    /** How far one ordinary meal moves the averages. */
    public static final double ALPHA = 0.15;
    /** Meals before any tier applies. */
    public static final int SETTLE_MEALS = 8;

    public enum Tier {
        UNSETTLED("Settling in", 0, 1.0),
        BLAND("Bland", 0, 0.75),
        PLAIN("Plain", 0, 1.0),
        WELL_FED("Well fed", 2, 1.0),
        HEARTY("Hearty", 4, 1.0),
        THRIVING("Thriving", 6, 1.0);

        public final String title;
        /** Extra max health in half-hearts. */
        public final int bonusHealth;
        /** Share of a meal's saturation the player keeps. */
        public final double saturationKept;

        Tier(String title, int bonusHealth, double saturationKept) {
            this.title = title;
            this.bonusHealth = bonusHealth;
            this.saturationKept = saturationKept;
        }

        public String effect() {
            if (bonusHealth > 0) return "+" + (bonusHealth / 2) + (bonusHealth == 2 ? " heart" : " hearts");
            if (saturationKept < 1) return "meals fill you up a little less (" + Math.round((1 - saturationKept) * 100) + "% less saturation)";
            return "no effect";
        }
    }

    /** The tier for a number of groups in the diet, once settled. */
    public static Tier tierFor(int healthyGroups) {
        if (healthyGroups <= 1) return Tier.BLAND;
        if (healthyGroups <= 3) return Tier.PLAIN;
        if (healthyGroups == 4) return Tier.WELL_FED;
        if (healthyGroups == 5) return Tier.HEARTY;
        return Tier.THRIVING;
    }

    /** A player's diet: one level per group (0..1) and meals eaten. Immutable. */
    public record State(double[] levels, int meals) {
        public static State fresh() {
            return new State(new double[GROUPS], 0);
        }

        public double level(Group g) {
            return levels[g.ordinal()];
        }

        public Set<Group> healthy() {
            Set<Group> out = EnumSet.noneOf(Group.class);
            for (Group g : Group.values()) if (levels[g.ordinal()] >= HEALTHY) out.add(g);
            return out;
        }

        public Tier tier() {
            return meals < SETTLE_MEALS ? Tier.UNSETTLED : tierFor(healthy().size());
        }

        public String format() {
            StringBuilder sb = new StringBuilder().append(meals);
            for (double l : levels) sb.append(' ').append(String.format(Locale.ROOT, "%.4f", l));
            return sb.toString();
        }

        public static State parse(String s) {
            String[] f = s.strip().split(" ");
            double[] l = new double[GROUPS];
            for (int i = 0; i < GROUPS && i + 1 < f.length; i++) l[i] = Math.max(0, Math.min(1, Double.parseDouble(f[i + 1])));
            return new State(l, Integer.parseInt(f[0]));
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof State s && s.meals == meals && Arrays.equals(s.levels, levels);
        }

        @Override
        public int hashCode() {
            return 31 * meals + Arrays.hashCode(levels);
        }
    }

    /** How much a meal of this many hunger points counts: snacks less, feasts more. */
    public static double weight(int nutrition) {
        return Math.max(1 / 3.0, Math.min(1.5, nutrition / 6.0));
    }

    /**
     * After eating a food in these groups (empty: no group, like rotten flesh) worth this much hunger: every
     * level drifts toward this meal's share, the food's groups splitting it evenly.
     */
    public static State eat(State s, Set<Group> groups, int nutrition) {
        double a = Math.min(0.5, ALPHA * weight(nutrition));
        double[] l = s.levels().clone();
        for (Group g : Group.values()) {
            double share = groups.contains(g) ? 1.0 / groups.size() : 0;
            l[g.ordinal()] = l[g.ordinal()] * (1 - a) + a * share;
        }
        return new State(l, s.meals() + 1);
    }

    /**
     * The food table: item id to groups. Lines are "&lt;item id&gt; &lt;group&gt;..." ("none" for a food in no group);
     * "#&lt;tag&gt; &lt;group&gt;..." lines say which groups a tagged (often modded) food falls back to.
     */
    public static final class Table {
        private final Map<String, Set<Group>> items = new LinkedHashMap<>();
        private final Map<String, Set<Group>> tags = new LinkedHashMap<>();
        private final List<String> problems = new ArrayList<>();

        public static Table parse(String text) {
            Table t = new Table();
            t.add(text, "table");
            return t;
        }

        /** Adds or replaces lines (later lines win), e.g. from the config's overrides. */
        public void add(String text, String source) {
            int n = 0;
            for (String raw : text.split("\n")) {
                n++;
                String line = raw.strip();
                int hash = line.indexOf(" #");
                if (hash >= 0) line = line.substring(0, hash).strip();
                if (line.isEmpty() || line.startsWith("//") || line.startsWith("# ")) continue;
                String[] f = line.split("\\s+");
                if (f.length < 2) {
                    problems.add(source + " line " + n + ": expected '<item or #tag> <group>...'");
                    continue;
                }
                Set<Group> gs = EnumSet.noneOf(Group.class);
                boolean bad = false;
                for (int i = 1; i < f.length; i++) {
                    if (f[i].equalsIgnoreCase("none")) continue;
                    try {
                        gs.add(Group.valueOf(f[i].toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException e) {
                        problems.add(source + " line " + n + ": unknown group " + f[i]);
                        bad = true;
                    }
                }
                if (bad) continue;
                if (f[0].startsWith("#")) tags.put(f[0].substring(1), Set.copyOf(gs));
                else items.put(f[0], Set.copyOf(gs));
            }
        }

        public Map<String, Set<Group>> items() {
            return items;
        }

        public Map<String, Set<Group>> tags() {
            return tags;
        }

        public List<String> problems() {
            return problems;
        }

        /** Groups for an item, given the tags it has; null if the table doesn't know it. */
        public Set<Group> groups(String item, Iterable<String> itemTags) {
            Set<Group> g = items.get(item);
            if (g != null) return g;
            for (var e : tags.entrySet()) {
                for (String t : itemTags) if (t.equals(e.getKey())) return e.getValue();
            }
            return null;
        }
    }

    /** A short line about which groups are missing, for the action bar. */
    public static String missing(State s) {
        List<String> out = new ArrayList<>();
        Set<Group> h = s.healthy();
        for (Group g : Group.values()) if (!h.contains(g)) out.add(g.title);
        return out.isEmpty() ? "all six groups" : "missing " + String.join(", ", out);
    }
}
