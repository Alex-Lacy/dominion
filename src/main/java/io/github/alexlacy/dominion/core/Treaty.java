package io.github.alexlacy.dominion.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Treaties: a land's owner (the host) grants a guest what the tier allows in the host's land, signed by both.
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

    /** One signed treaty: the host lets the guest do what the tier allows in the host's land. One way only. */
    public record Grant(long serial, UUID host, UUID guest, Tier tier, String terms) {}

    /** Longest terms a treaty may carry (they're shown on both copies). */
    public static final int MAX_TERMS = 240;

    /**
     * Every treaty in force, by serial. Each is one-way: a host grants a guest a tier in the host's own land. A
     * bilateral treaty is two of them, one signed in each player's land. A newer treaty between the same host
     * and guest replaces the older one (whose copies then read as superseded).
     */
    public static final class Table {
        private final Map<Long, Grant> grants = new java.util.LinkedHashMap<>();
        private long nextSerial = 1;

        /** What guest may do in host's land: ALLIANCE in their own land, NONE without a treaty. */
        public Tier get(UUID host, UUID guest) {
            if (host.equals(guest)) return Tier.ALLIANCE;
            for (Grant g : grants.values()) if (g.host.equals(host) && g.guest.equals(guest)) return g.tier;
            return Tier.NONE;
        }

        /** Records a newly signed treaty (replacing any between the same host and guest). Returns it. */
        public Grant sign(UUID host, UUID guest, Tier tier, String terms) {
            if (host.equals(guest) || tier == Tier.NONE) throw new IllegalArgumentException("a treaty needs two players and a tier");
            grants.values().removeIf(g -> g.host.equals(host) && g.guest.equals(guest));
            Grant g = new Grant(nextSerial++, host, guest, tier, clean(terms));
            grants.put(g.serial, g);
            return g;
        }

        public static String clean(String terms) {
            String t = terms == null ? "" : terms.replace('\n', ' ').replace('\r', ' ').strip();
            return t.length() > MAX_TERMS ? t.substring(0, MAX_TERMS) : t;
        }

        public @org.jspecify.annotations.Nullable Grant bySerial(long serial) {
            return grants.get(serial);
        }

        /** Voids a treaty (a copy was destroyed). Returns it, or null if it wasn't in force. */
        public @org.jspecify.annotations.Nullable Grant voidSerial(long serial) {
            return grants.remove(serial);
        }

        /** Ends every treaty between two players, either way. Returns how many. */
        public int endBetween(UUID a, UUID b) {
            int before = grants.size();
            grants.values().removeIf(g -> (g.host.equals(a) && g.guest.equals(b)) || (g.host.equals(b) && g.guest.equals(a)));
            return before - grants.size();
        }

        /** Treaties p is party to, either side. */
        public java.util.List<Grant> of(UUID p) {
            java.util.List<Grant> out = new java.util.ArrayList<>();
            for (Grant g : grants.values()) if (g.host.equals(p) || g.guest.equals(p)) out.add(g);
            return out;
        }

        public int size() {
            return grants.size();
        }

        public String format() {
            StringBuilder sb = new StringBuilder();
            sb.append("serial ").append(nextSerial).append('\n');
            for (Grant g : grants.values()) {
                sb.append("grant ").append(g.serial).append(' ').append(g.host).append(' ').append(g.guest).append(' ')
                        .append(g.tier.id).append(' ').append(g.terms).append('\n');
            }
            return sb.toString();
        }

        public static Table parse(String text) {
            Table t = new Table();
            for (String line : text.split("\n")) {
                String[] f = line.strip().split(" ", 6);
                try {
                    if (f.length == 2 && f[0].equals("serial")) {
                        t.nextSerial = Math.max(t.nextSerial, Long.parseLong(f[1]));
                    } else if (f.length >= 5 && f[0].equals("grant")) {
                        Tier tier = Tier.byId(f[4]);
                        long serial = Long.parseLong(f[1]);
                        if (tier == null || tier == Tier.NONE) continue;
                        t.grants.put(serial, new Grant(serial, UUID.fromString(f[2]), UUID.fromString(f[3]), tier, f.length == 6 ? f[5] : ""));
                        t.nextSerial = Math.max(t.nextSerial, serial + 1);
                    } else if (f.length == 3) {
                        // Before treaties were one-way: a mutual treaty becomes one each way.
                        Tier tier = Tier.byId(f[2]);
                        if (tier == null || tier == Tier.NONE) continue;
                        UUID a = UUID.fromString(f[0]), b = UUID.fromString(f[1]);
                        t.sign(a, b, tier, "");
                        t.sign(b, a, tier, "");
                    }
                } catch (IllegalArgumentException ignored) {
                    // a damaged line is skipped
                }
            }
            return t;
        }
    }
}
