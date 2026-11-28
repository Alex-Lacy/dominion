package io.github.alexlacy.dominion.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Treaties between pairs of players: both sign, and each may then do in the other's land what the tier allows.
 * PASSAGE: wooden doors, trapdoors and fence gates. TRUST: also buttons and levers (so iron doors), chests and
 * other containers. ALLIANCE: also building, breaking, farming and animals. Each tier includes the ones below.
 */
public final class Treaty {
    public enum Tier {
        NONE("none", "no treaty"),
        PASSAGE("passage", "wooden doors, trapdoors and fence gates"),
        TRUST("trust", "doors, buttons and levers (so iron doors), chests and other containers"),
        ALLIANCE("alliance", "everything: build, break, farm, animals, doors and containers");

        public final String id, allows;

        Tier(String id, String allows) {
            this.id = id;
            this.allows = allows;
        }

        public String title() {
            return Character.toUpperCase(id.charAt(0)) + id.substring(1);
        }

        public boolean atLeast(Tier t) {
            return ordinal() >= t.ordinal();
        }

        public static Tier byId(String s) {
            for (Tier t : values()) if (t.id.equals(s.toLowerCase(Locale.ROOT))) return t;
            return null;
        }
    }

    /** All treaties, keyed by the pair (order doesn't matter). */
    public static final class Table {
        private final Map<String, Tier> pairs = new HashMap<>();

        static String key(UUID a, UUID b) {
            String x = a.toString(), y = b.toString();
            return x.compareTo(y) < 0 ? x + " " + y : y + " " + x;
        }

        public Tier get(UUID a, UUID b) {
            if (a.equals(b)) return Tier.ALLIANCE;
            return pairs.getOrDefault(key(a, b), Tier.NONE);
        }

        public void set(UUID a, UUID b, Tier t) {
            if (t == Tier.NONE) pairs.remove(key(a, b));
            else pairs.put(key(a, b), t);
        }

        /** Everyone p has a treaty with, and its tier. */
        public Map<UUID, Tier> of(UUID p) {
            Map<UUID, Tier> out = new HashMap<>();
            pairs.forEach((k, t) -> {
                String[] u = k.split(" ");
                if (u[0].equals(p.toString())) out.put(UUID.fromString(u[1]), t);
                else if (u[1].equals(p.toString())) out.put(UUID.fromString(u[0]), t);
            });
            return out;
        }

        public String format() {
            StringBuilder sb = new StringBuilder();
            pairs.forEach((k, t) -> sb.append(k).append(' ').append(t.id).append('\n'));
            return sb.toString();
        }

        public static Table parse(String text) {
            Table t = new Table();
            for (String line : text.split("\n")) {
                String[] f = line.strip().split(" ");
                if (f.length != 3) continue;
                try {
                    Tier tier = Tier.byId(f[2]);
                    if (tier != null) t.set(UUID.fromString(f[0]), UUID.fromString(f[1]), tier);
                } catch (IllegalArgumentException ignored) {
                    // a damaged line is skipped
                }
            }
            return t;
        }
    }
}
