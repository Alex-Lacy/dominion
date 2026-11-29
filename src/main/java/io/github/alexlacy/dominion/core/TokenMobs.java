package io.github.alexlacy.dominion.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The biome token mob table (data/dominion/token_mobs/token_mobs.txt). Pure Java so the balance is unit-tested. */
public final class TokenMobs {
    public static final Set<String> BASES = Set.of("zombie", "husk", "drowned", "skeleton", "stray", "bogged", "spider", "creeper");

    /** An effect: id, level (1 = I) and, for hit effects, seconds. */
    public record Effect(String id, int level, int seconds) {
        public int amplifier() { return level - 1; }
    }

    /**
     * from: the base mob whose natural spawns it replaces (usually its own base; a Peak Stray stands in for
     * skeletons, since strays don't spawn on jagged peaks). drops: an item that replaces its base mob's bones.
     * natural=false: never spawns on its own (only from another token's split=; no emerald, not a trophy).
     * baby=true: always a baby. split=<id>: on death, a puff of dust and that token takes its place.
     * aftershock=<radius>:<ticks> (creepers): a second, smaller blast where it went off, after that delay.
     * fuse, blast (creepers only, 0 = vanilla): fuse in ticks (vanilla 30) and explosion radius (vanilla 3).
     */
    public record Token(String id, String biome, String base, int tint, double hp, double speed, double damage,
                        double armor, double knockback, double scale, Effect spawn, Effect hit, String from, String drops, int fuse, int blast,
                        boolean natural, boolean baby, String split, int aftershock, int aftershockDelay) {}

    private final List<Token> tokens;
    private final List<String> problems;

    private TokenMobs(List<Token> tokens, List<String> problems) {
        this.tokens = List.copyOf(tokens);
        this.problems = List.copyOf(problems);
    }

    public List<Token> tokens() { return tokens; }

    public List<String> problems() { return problems; }

    public Map<String, Token> byBiome() {
        Map<String, Token> m = new LinkedHashMap<>();
        for (Token t : tokens) if (t.natural()) m.put(t.biome(), t);
        return m;
    }

    public static TokenMobs parse(String text) {
        List<Token> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int n = 0;
        for (String raw : text.split("\n")) {
            n++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\s+");
            if (!f[0].equals("token") || f.length < 5) {
                problems.add("line " + n + ": expected 'token <id> <biome> <base> <tint> ...'");
                continue;
            }
            try {
                double hp = 1, speed = 1, damage = 1, armor = 0, kb = 0, scale = 1;
                int fuse = 0, blast = 0;
                boolean natural = true, baby = false;
                String split = null;
                int aftershock = 0, aftershockDelay = 0;
                Effect spawn = null, hit = null;
                String from = f[3], drops = null;
                for (int i = 5; i < f.length; i++) {
                    String[] kv = f[i].split("=", 2);
                    if (kv.length != 2) throw new IllegalArgumentException("bad setting " + f[i]);
                    switch (kv[0]) {
                        case "hp" -> hp = Double.parseDouble(kv[1]);
                        case "speed" -> speed = Double.parseDouble(kv[1]);
                        case "damage" -> damage = Double.parseDouble(kv[1]);
                        case "armor" -> armor = Double.parseDouble(kv[1]);
                        case "knockback" -> kb = Double.parseDouble(kv[1]);
                        case "scale" -> scale = Double.parseDouble(kv[1]);
                        case "spawn" -> spawn = effect(kv[1], false);
                        case "hit" -> hit = effect(kv[1], true);
                        case "from" -> from = kv[1];
                        case "natural" -> natural = Boolean.parseBoolean(kv[1]);
                        case "baby" -> baby = Boolean.parseBoolean(kv[1]);
                        case "split" -> split = kv[1];
                        case "aftershock" -> {
                            String[] a = kv[1].split(":");
                            aftershock = Integer.parseInt(a[0]);
                            aftershockDelay = a.length > 1 ? Integer.parseInt(a[1]) : 20;
                        }
                        case "fuse" -> fuse = Integer.parseInt(kv[1]);
                        case "blast" -> blast = Integer.parseInt(kv[1]);
                        case "drops" -> drops = kv[1].contains(":") ? kv[1] : "minecraft:" + kv[1];
                        default -> throw new IllegalArgumentException("unknown setting " + kv[0]);
                    }
                }
                if ((fuse != 0 || blast != 0 || aftershock != 0) && !f[3].equals("creeper")) throw new IllegalArgumentException("fuse, blast and aftershock are for creepers");
                if (fuse < 0 || blast < 0 || blast > 8) throw new IllegalArgumentException("fuse must be 0+ and blast 0 to 8");
                if (!BASES.contains(f[3])) throw new IllegalArgumentException("unknown base " + f[3]);
                if (!BASES.contains(from)) throw new IllegalArgumentException("unknown from " + from);
                if (!f[1].matches("[a-z0-9_]+")) throw new IllegalArgumentException("bad id " + f[1]);
                String biome = f[2].contains(":") ? f[2] : "minecraft:" + f[2];
                out.add(new Token(f[1], biome, f[3], Integer.parseInt(f[4], 16), hp, speed, damage, armor, kb, scale, spawn, hit, from, drops, fuse, blast, natural, baby, split, aftershock, aftershockDelay));
            } catch (RuntimeException e) {
                problems.add("line " + n + ": " + e.getMessage());
            }
        }
        Set<String> ids = new java.util.HashSet<>();
        for (Token t : out) ids.add(t.id());
        for (Token t : out) if (t.split() != null && !ids.contains(t.split())) problems.add(t.id() + ": split to unknown token " + t.split());
        return new TokenMobs(out, problems);
    }

    /** Tokens that spawn on their own in a biome (not the ones another token splits into). */
    public List<Token> naturalTokens() {
        return tokens.stream().filter(Token::natural).toList();
    }

    private static Effect effect(String s, boolean timed) {
        String[] p = s.split(":");
        // Effect ids may be namespaced: minecraft:poison:1:3
        int k = p.length - (timed ? 2 : 1);
        if (k < 1) throw new IllegalArgumentException("bad effect " + s);
        String id = String.join(":", java.util.Arrays.copyOfRange(p, 0, k));
        if (!id.contains(":")) id = "minecraft:" + id;
        return new Effect(id, Integer.parseInt(p[k]), timed ? Integer.parseInt(p[k + 1]) : 0);
    }
}
